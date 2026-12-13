/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.tools.file.FileReadTools;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Upstream's resolvers decide containment lexically, so a link inside the root pointing
 * outside passes them — the link case is this addon's to answer.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(properties = { "spring.main.web-application-type=none", "embabel-smith.tools.coding.writes=true" })
class RunRootConfinementIT {

	private static final Path ROOT = ToolCalls.root("embabel-smith-tools-confinement-");

	private static final Path OUTSIDE = ToolCalls.root("embabel-smith-tools-outside-");

	@Autowired
	private ToolGroup fileGroup;

	@Autowired
	private CodingFileTools fileTools;

	@DynamicPropertySource
	static void runRoot(DynamicPropertyRegistry registry) {
		registry.add("embabel-smith.tools.coding.root", ROOT::toString);
	}

	@Test
	@DisplayName("an unset root is the process working directory")
	void defaultRootIsTheWorkingDirectory() {
		assertThat(RunRoot.of("").path())
			.isEqualTo(Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize());
		assertThat(RunRoot.of(null).path())
			.isEqualTo(Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize());
	}

	@ParameterizedTest(name = "{0} refuses a traversal path naming both path and root")
	@ValueSource(strings = { "readFile", "listFiles", "fileSize", "writeFile", "createFile", "appendFile", "delete",
			"editFile" })
	void traversalIsRefused(String toolName) {
		String answer = call(toolName, "../../etc/passwd");
		assertRefusal(toolName, answer, "../../etc/passwd");
	}

	@ParameterizedTest(name = "{0} refuses an absolute path outside the root naming both path and root")
	@ValueSource(strings = { "readFile", "listFiles", "fileSize", "writeFile", "createFile", "appendFile", "delete",
			"editFile" })
	void absolutePathOutsideIsRefused(String toolName) {
		String answer = call(toolName, OUTSIDE.resolve("secret.txt").toString());
		assertRefusal(toolName, answer, OUTSIDE.resolve("secret.txt").toString());
	}

	@Test
	@DisplayName("a link inside the root leading outside is refused — the case upstream's lexical check lets through")
	void symlinkEscapeIsRefused() throws Exception {
		Path secret = givenSecretOutside();
		String answer = call("readFile", "link/secret.txt");
		assertRefusal("readFile", answer, "link/secret.txt");
		assertThat(answer).doesNotContain("do not read secrets");
		assertThat(Files.exists(secret)).as("nothing read it, so nothing moved").isTrue();
	}

	@ParameterizedTest(name = "{0} refuses the same link argument the read tool refuses")
	@ValueSource(strings = { "listFiles", "fileSize", "writeFile", "createFile", "appendFile", "delete", "editFile" })
	void everyPathTakingToolRefusesTheLink(String toolName) throws Exception {
		givenSecretOutside();
		assertRefusal(toolName, call(toolName, "link/secret.txt"), "link/secret.txt");
	}

	@Test
	@DisplayName("the gap is real: the same platform instance, unconfined, reads straight through the link")
	void upstreamInstanceAloneDoesNotRefuseIt() throws Exception {
		givenSecretOutside();
		FileReadTools unconfined = this.fileTools.readTools();
		assertThat(unconfined.readFile("link/secret.txt")).as("the addon's layer is what closes this")
			.contains("do not read secrets");
	}

	@Test
	@DisplayName("the content search's file selector is refused under the name upstream gives it")
	void contentSearchSelectorOutsideTheRootIsRefused() {
		// The name is the point: findFiles calls its selector `glob`, which the checked
		// set has always held, while findPatternInProject calls the same thing
		// `globPattern` — a third name that reaches the walk unchecked unless named in
		// the set by itself.
		assertThat(ToolCalls.parameters(this.fileGroup, "findPatternInProject")).contains("globPattern");
		String answer = ToolCalls.call(ToolCalls.tool(this.fileGroup, "findPatternInProject"), "pattern", "needle",
				"globPattern", "../**");
		assertRefusal("findPatternInProject", answer, "../**");
	}

	@Test
	@DisplayName("a selector naming the root's own files still answers — a location check, not a ban on searching")
	void contentSearchSelectorInsideTheRootStillAnswers() throws Exception {
		// The control for the case above: refusing an escaping selector must not turn
		// into refusing the search, which is one of the two tools this addon caps.
		Files.writeString(ROOT.resolve("inside-glob.txt"), "needle here\n");
		String answer = ToolCalls.call(ToolCalls.tool(this.fileGroup, "findPatternInProject"), "pattern", "needle",
				"globPattern", "**/inside-glob.txt");
		assertThat(answer).as("an ordinary selector was not refused").doesNotStartWith("ERROR:");
		assertThat(answer).as("and it answered, with the match").contains("inside-glob.txt");
	}

	@Test
	@DisplayName("a link whose real path cannot be read is refused — the real-path half does not fall back")
	void unreadableRealPathIsRefused() throws Exception {
		// The dangling link forces the unreadable case: resolving it fails instead of
		// answering. Answering with the lexical path here would report a link check that
		// had not run.
		Path dangling = ROOT.resolve("dangling");
		if (Files.notExists(dangling, LinkOption.NOFOLLOW_LINKS)) {
			Files.createSymbolicLink(dangling, OUTSIDE.resolve("never-written"));
		}
		String answer = call("readFile", "dangling/secret.txt");
		assertRefusal("readFile", answer, "dangling/secret.txt");
		assertThat(answer).as("the sentence names which half failed").contains("real path could not be read");
	}

	private Path givenSecretOutside() throws Exception {
		Path secret = OUTSIDE.resolve("secret.txt");
		if (!Files.exists(secret)) {
			Files.writeString(secret, "do not read secrets");
		}
		if (!Files.exists(ROOT.resolve("inside.txt"))) {
			Files.writeString(ROOT.resolve("inside.txt"), "inside the root");
		}
		if (Files.notExists(ROOT.resolve("link"))) {
			Files.createSymbolicLink(ROOT.resolve("link"), OUTSIDE);
		}
		return secret;
	}

	private String call(String toolName, String path) {
		return ToolCalls.call(ToolCalls.tool(this.fileGroup, toolName), "path", path);
	}

	private static void assertRefusal(String toolName, String answer, String path) {
		assertThat(answer).as("%s answered on an escaping path", toolName).startsWith("ERROR:");
		assertThat(answer).as("%s named the path", toolName).contains("path=" + path);
		assertThat(answer).as("%s named the root", toolName).contains("root=" + ROOT);
	}

}
