/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.skill.script;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The fetch allowlist, pinned offline: a script sees {@code fetch} only when an operator
 * allowed domains, the host bridge refuses any other host before a request leaves the
 * JVM, and an allowed fetch comes back with its status and body. No external network is
 * touched — the one allowed request goes to a loopback server this test owns.
 *
 * <p>
 * The end-to-end cases run the shape real skill scripts take: a plain {@code .js} file
 * whose {@code async main()} awaits the fetch, so the polyfill's host call and the
 * guest's await have to meet without a module and without Node.
 *
 * @author Ivan Rodriguez
 */
class GraalJsSkillScriptExecutionEngineFetchTest {

	@TempDir
	Path tmp;

	@Test
	void anEngineWithNoAllowListInstallsNoFetch() throws IOException {
		SkillScript script = script("no-allow-list", "probe.js", "console.log(typeof fetch)");

		ScriptExecutionResult result = engine(Set.of()).execute(script, List.of(), "", List.of());

		assertThat(stdoutOf(result))
			.as("the default, and what the builder installs, denies network by offering no fetch at all")
			.isEqualTo("undefined\n");
	}

	@Test
	void aFetchToAnAllowedHostIsCarriedOutAndItsAnswerComesBack() throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", (exchange) -> {
			byte[] body = "hello from the host".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
		try {
			int port = server.getAddress().getPort();
			SkillScript script = script("allowed-fetch", "lookup.js", """
					async function main() {
					  const response = await fetch('http://127.0.0.1:%d/anything');
					  console.log(response.status + '|' + response.statusText + '|' + (await response.text()));
					}
					main();
					""".formatted(port));

			ScriptExecutionResult result = engine(Set.of("127.0.0.1")).execute(script, List.of(), "", List.of());

			assertThat(stdoutOf(result)).as("the guest's await meets the host-carried answer, status and body intact")
				.isEqualTo("200|OK|hello from the host\n");
		}
		finally {
			server.stop(0);
		}
	}

	@Test
	void aFetchToAHostOutsideTheAllowListIsRefusedAndTheScriptHearsIt() throws IOException {
		SkillScript script = script("denied-fetch", "lookup.js", """
				async function main() {
				  try {
				    await fetch('https://evil.com/anything');
				    console.log('not refused');
				  }
				  catch (cause) {
				    console.error('refused: ' + cause);
				    process.exit(4);
				  }
				}
				main();
				""");

		ScriptExecutionResult result = engine(Set.of("example.com")).execute(script, List.of(), "", List.of());

		assertThat(result).isInstanceOf(ScriptExecutionResult.Success.class);
		ScriptExecutionResult.Success success = (ScriptExecutionResult.Success) result;
		assertThat(success.getExitCode()).as("the script's own handler ran, so the refusal is catchable").isEqualTo(4);
		assertThat(success.getStderr()).contains("refused:");
	}

	@Test
	void aNameThatMerelyEndsLikeADomainIsRefused() {
		GraalJsSkillScriptExecutionEngine.Bridge bridge = bridge(Set.of("example.com"));

		assertThatThrownBy(() -> bridge.fetch("https://notexample.com/", "GET", "{}", null))
			.isInstanceOf(SecurityException.class);
		assertThatThrownBy(() -> bridge.fetch("https://example.com.evil.com/", "GET", "{}", null))
			.as("the classic allowlist hole: a host that merely ends in the domain's name")
			.isInstanceOf(SecurityException.class)
			.hasMessageContaining("example.com.evil.com");
	}

	@Test
	void theDomainRuleMatchesASubdomainAndOnlyAtDotBoundaries() {
		GraalJsSkillScriptExecutionEngine.Bridge bridge = bridge(Set.of("example.com"));

		assertThat(bridge.isAllowedFetchDomain("example.com")).isTrue();
		assertThat(bridge.isAllowedFetchDomain("api.example.com")).isTrue();
		assertThat(bridge.isAllowedFetchDomain("deep.sub.example.com")).isTrue();
		assertThat(bridge.isAllowedFetchDomain("API.Example.COM")).as("the rule is case-insensitive").isTrue();
		assertThat(bridge.isAllowedFetchDomain("notexample.com")).isFalse();
		assertThat(bridge.isAllowedFetchDomain("example.com.evil.com")).isFalse();
		assertThat(bridge.isAllowedFetchDomain(null)).as("a URL with no host reaches no domain").isFalse();
		assertThat(bridge(Set.of()).isAllowedFetchDomain("example.com"))
			.as("an empty list allows nothing, fetch or not")
			.isFalse();
	}

	@Test
	void onlyHttpUrlsAreCarried() {
		GraalJsSkillScriptExecutionEngine.Bridge bridge = bridge(Set.of("example.com"));

		assertThatThrownBy(() -> bridge.fetch("ftp://example.com/file", "GET", "{}", null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("only http and https");
		assertThatThrownBy(() -> bridge.fetch("file:///etc/passwd", "GET", "{}", null))
			.as("the scheme a hostile script reaches for first")
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("only http and https");
	}

	private GraalJsSkillScriptExecutionEngine engine(Set<String> allowedFetchDomains) {
		return new GraalJsSkillScriptExecutionEngine(GraalJsSkillScriptExecutionEngine.DEFAULT_TIMEOUT_MILLIS,
				GraalJsSkillScriptExecutionEngine.DEFAULT_STATEMENT_LIMIT,
				GraalJsSkillScriptExecutionEngine.DEFAULT_MAX_OUTPUT_CHARS,
				GraalJsSkillScriptExecutionEngine.DEFAULT_MAX_SCRIPT_BYTES, this.tmp, allowedFetchDomains);
	}

	private GraalJsSkillScriptExecutionEngine.Bridge bridge(Set<String> allowedFetchDomains) {
		GraalJsSkillScriptExecutionEngine engine = engine(allowedFetchDomains);
		return engine.new Bridge(this.tmp, List.of(), this.tmp);
	}

	private SkillScript script(String name, String fileName, String source) throws IOException {
		Path dir = this.tmp.resolve("skills").resolve(name);
		Files.createDirectories(dir.resolve("scripts"));
		Files.writeString(dir.resolve("scripts").resolve(fileName), source, StandardCharsets.UTF_8);
		return new SkillScript(name, fileName, ScriptLanguage.JAVASCRIPT, dir);
	}

	private static String stdoutOf(ScriptExecutionResult result) {
		assertThat(result).isInstanceOf(ScriptExecutionResult.Success.class);
		return ((ScriptExecutionResult.Success) result).getStdout();
	}

}
