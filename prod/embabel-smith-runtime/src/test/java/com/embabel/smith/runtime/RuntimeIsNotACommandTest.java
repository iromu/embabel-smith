/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.smith.runtime.core.TrustTier;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The runtime is a service and not a command: the {@code run} command was retired, and
 * this pins the absence where a resurrection would have to touch — the pom, the deleted
 * class, and a boot handed its arguments through {@code @SpringBootTest(args)} rather
 * than {@code main}, whose JVM-wide system properties would stay set for every later test
 * in the same surefire JVM. The source they name resolves to readable packs, so the
 * boot's inaction is not a run that died on its way in. See docs/architecture/runtime.md
 * §Served surface.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		args = { "run", "--source=folder:${user.dir}/src/test/resources/a2a-test-packs", "--goal=explainDone",
				"--input=Explain how a coffee machine works" },
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
				"OPENAI_CUSTOM_API_KEY=sk-not-a-command", "OPENAI_CUSTOM_MODELS=not-a-command-model",
				"embabel.models.default-llm=not-a-command-model", })
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RuntimeIsNotACommandTest {

	/** One {@code <dependency>} declaration, comments in the file excluded. */
	private static final Pattern DEPENDENCY = Pattern.compile("<dependency>.*?</dependency>", Pattern.DOTALL);

	private static final String RUN_COMMAND = "com.embabel.smith.runtime.cli.RunCommand";

	@LocalServerPort
	private int port;

	@Autowired
	private AgentPlatform platform;

	@Test
	void theModuleDeclaresNoCommandLineLibrary() {
		var pom = modulePom();

		assertThat(pom).as("the module pom the declaration would be added to").exists();
		assertThat(dependencyBlocks(pom)).as("dependencies declared in %s naming a command-line library", pom)
			.noneMatch((declaration) -> declaration.contains("picocli"));
	}

	@Test
	void theDeletedRunCommandIsNotOnTheClasspath() {
		assertThatThrownBy(() -> Class.forName(RUN_COMMAND)).isInstanceOf(ClassNotFoundException.class);
	}

	@Test
	@Order(1)
	void handedRunArgumentsItServesAndSelectsNoGoal() {
		assertThat(get("/api/v1/platform-info").statusCode())
			.as("the arguments a command would have taken did not stop it serving")
			.isEqualTo(200);
		assertThat(this.platform.getGoals()).as("goals after a boot handed a source and a goal").isEmpty();
	}

	/**
	 * Control for the empty set above: goals reach the platform only when a run deploys a
	 * source. The goal asked for is one the source does not export, so it deploys and
	 * then fails before reaching a model.
	 */
	@Test
	@Order(2)
	void aGoalRunIsWhatPutsGoalsOnThePlatform(@TempDir Path tmp) throws IOException {
		var library = TestPacks.library(tmp, "explain");
		var service = new AgentSpecRunService(this.platform, tmp.resolve("runs.jsonl"));

		assertThat(service.run("folder:" + library, "noSuchGoal", "go", null, TrustTier.STANDARD).success()).isFalse();

		assertThat(this.platform.getGoals()).as("goals after a run of a source with one exported goal").isNotEmpty();
	}

	private static Path modulePom() {
		var origin = codeSource();
		for (var dir = origin; dir != null; dir = dir.getParent()) {
			var pom = dir.resolve("pom.xml");
			if (Files.isRegularFile(pom) && Files.isDirectory(dir.resolve("src/main/java"))) {
				return pom;
			}
		}
		throw new IllegalStateException("No module pom found above " + origin);
	}

	private static Path codeSource() {
		try {
			return Path.of(SmithRuntimeApplication.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		}
		catch (URISyntaxException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static List<String> dependencyBlocks(Path pom) {
		try {
			return DEPENDENCY.matcher(Files.readString(pom)).results().map(MatchResult::group).toList();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private HttpResponse<String> get(String path) {
		try {
			var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + path)).GET().build();
			return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
