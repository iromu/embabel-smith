/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.io.MultiAgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Offline tests for the folder-upload Import: a multipart request carrying several
 * complete agents imports each one; one invalid agent is reported in {@code failed}
 * without aborting the folder; untrusted relative paths (traversal, absolute) are refused
 * into {@code failed} and never written outside the temp root; and an upload with no
 * manifest anywhere fails with a clear folder-level error. A {@code failed} entry names
 * the agent in the client's own terms — the picked folder when the agent sits at the root
 * of the upload — and its reason never leaks the server's temp directory.
 */
class AgentSpecUploadControllerTest {

	@TempDir
	Path sourceRoot;

	private final ProcessStore store = mock(ProcessStore.class);

	private final AgentSpecUploadController controller = new AgentSpecUploadController(this.store);

	/** The same sound spec as the store tests, named, with a reachable goal. */
	private static AgentSpec spec(String name) {
		return specWithGoalOutput(name, "Insight");
	}

	/** A spec whose goal names no output type — invalid by the shared flow rule. */
	private static AgentSpec invalidSpec(String name) {
		return specWithGoalOutput(name, null);
	}

	private static AgentSpec specWithGoalOutput(String name, String goalOutput) {
		GoalStepSpec goal = new GoalStepSpec(GoalStepSpec.STEP_TYPE, name + "-goal", "", goalOutput, true);
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), goal,
				List.of(ActionStepSpec.action("summarise", "summarise the input", List.of("UserInput"), "Insight",
						"summarise {{userInput.content}}")),
				List.of(new DynamicTypeDef("Insight", "the insight", null, null, null)));
	}

	/**
	 * A spec whose step asks for an input no declaration or framework type answers to.
	 */
	private static AgentSpec specWithDanglingInput(String name) {
		GoalStepSpec goal = new GoalStepSpec(GoalStepSpec.STEP_TYPE, name + "-goal", "", "Insight", true);
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), goal,
				List.of(ActionStepSpec.action("summarise", "summarise the input", List.of("UserInput", "Ghost"),
						"Insight", "summarise {{userInput.content}} and {{ghost.content}}")),
				List.of(new DynamicTypeDef("Insight", "the insight", null, null, null)));
	}

	/**
	 * A multi-agent specification member no earlier agent feeds: its only input is one
	 * nothing produces.
	 */
	private static AgentSpec disconnectedAgent(String name) {
		GoalStepSpec goal = new GoalStepSpec(GoalStepSpec.STEP_TYPE, name + "-goal", "", "Insight", true);
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), goal,
				List.of(ActionStepSpec.action("summarise", "summarise the ghost", List.of("Ghost"), "Insight",
						"summarise {{ghost.content}}")),
				List.of(new DynamicTypeDef("Insight", "the insight", null, null, null)));
	}

	private void storeSaves() {
		when(this.store.saveAgentSpec(any())).thenAnswer((invocation) -> {
			AgentSpec saved = invocation.getArgument(0);
			return new ProcessStore.AgentSpecRecord(saved.name(), "insight", 1, "2026-12-03T00:00:00Z");
		});
	}

	/** The files under {@code dir} as parts named by their path under {@code base}. */
	private static List<MockMultipartFile> partsUnder(Path base, Path dir) throws IOException {
		List<MockMultipartFile> parts = new ArrayList<>();
		try (var files = Files.walk(dir)) {
			for (Path file : files.filter(Files::isRegularFile).toList()) {
				String relative = base.relativize(file).toString().replace('\\', '/');
				parts.add(new MockMultipartFile("files", relative, "application/yaml", Files.readAllBytes(file)));
			}
		}
		return parts;
	}

	private static MockMultipartFile raw(String filename, String content) {
		return new MockMultipartFile("files", filename, "application/yaml", content.getBytes());
	}

	private static UploadAgentSpecsResponse upload(AgentSpecUploadController controller, List<MockMultipartFile> parts,
			String prefix) {
		return controller.uploadAgentSpecs(parts.toArray(MockMultipartFile[]::new), prefix);
	}

	private void writeSpec(Path dir, AgentSpec spec) throws IOException {
		new AgentSpecWriter().write(spec, dir);
	}

	@Nested
	class ImportingAFolderOfAgents {

		@Test
		void importsEveryCompleteAgentAndSavesEachOne() throws IOException {
			storeSaves();
			writeSpec(sourceRoot.resolve("multi/alpha"), spec("alpha"));
			writeSpec(sourceRoot.resolve("multi/beta"), spec("beta"));
			List<MockMultipartFile> parts = partsUnder(sourceRoot, sourceRoot.resolve("multi"));

			UploadAgentSpecsResponse response = upload(controller, parts, "multi");

			assertThat(response.ok()).isTrue();
			assertThat(response.imported()).extracting("name").containsExactlyInAnyOrder("alpha", "beta");
			assertThat(response.imported()).extracting("path").containsExactlyInAnyOrder("alpha", "beta");
			assertThat(response.failed()).isEmpty();
			verify(store, times(2)).saveAgentSpec(any());
		}

		@Test
		void reportsAFolderWithNoAgentAsAClearError() throws IOException {
			List<MockMultipartFile> parts = List.of(raw("notes/readme.txt", "just a note"));

			UploadAgentSpecsResponse response = upload(controller, parts, null);

			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("manifest.yml");
			assertThat(response.imported()).isEmpty();
			verify(store, never()).saveAgentSpec(any());
		}

	}

	@Nested
	class ImportingAnMultiAgentSpec {

		private void storeSavesMultiAgentSpec() {
			when(store.saveMultiAgentSpec(any())).thenAnswer((invocation) -> {
				MultiAgentSpec saved = invocation.getArgument(0);
				return new ProcessStore.MultiAgentSpecRecord(saved.process(), saved.agents().size(),
						"2026-12-06T00:00:00Z");
			});
		}

		private void writeMultiAgentSpec(Path dir, String process, AgentSpec... agents) throws IOException {
			new MultiAgentSpecWriter().write(new MultiAgentSpec(process, List.of(agents)), dir);
		}

		/**
		 * The ruling: a folder holding {@code agents.yml} imports as one
		 * multi-agent-spec, and its member folders — each a complete agent with its own
		 * manifest — are not imported separately.
		 */
		@Test
		void importsAFolderHoldingAgentsYmlAsOneMultiAgentSpec() throws IOException {
			storeSavesMultiAgentSpec();
			writeMultiAgentSpec(sourceRoot.resolve("coding-agent"), "coding-agent", spec("survey"), spec("change"));

			List<MockMultipartFile> parts = partsUnder(sourceRoot, sourceRoot.resolve("coding-agent"));
			UploadAgentSpecsResponse response = upload(controller, parts, "coding-agent");

			assertThat(response.ok()).isTrue();
			assertThat(response.imported()).hasSize(1);
			assertThat(response.imported().get(0).name()).isEqualTo("coding-agent");
			assertThat(response.imported().get(0).multiAgentSpec()).isTrue();
			assertThat(response.failed()).isEmpty();
			verify(store, times(1)).saveMultiAgentSpec(any());
			verify(store, never()).saveAgentSpec(any());
		}

		/**
		 * The catalog shape: a multi-agent specification subfolder beside standalone
		 * specs. The multi-agent-spec lands once; the standalone spec lands as an agent;
		 * the multi-agent-spec's members land nowhere.
		 */
		@Test
		void importsAMixedFolderWithTheMultiAgentSpecOnceAndItsMembersNotAtAll() throws IOException {
			storeSaves();
			storeSavesMultiAgentSpec();
			writeMultiAgentSpec(sourceRoot.resolve("specs/coding-agent"), "coding-agent", spec("survey"),
					spec("change"));
			writeSpec(sourceRoot.resolve("specs/standalone"), spec("standalone"));

			List<MockMultipartFile> parts = partsUnder(sourceRoot, sourceRoot.resolve("specs"));
			UploadAgentSpecsResponse response = upload(controller, parts, "specs");

			assertThat(response.ok()).isTrue();
			assertThat(response.imported()).extracting(UploadAgentSpecsResponse.Imported::name)
				.containsExactlyInAnyOrder("coding-agent", "standalone");
			assertThat(response.imported()).filteredOn(UploadAgentSpecsResponse.Imported::multiAgentSpec)
				.extracting(UploadAgentSpecsResponse.Imported::name)
				.containsExactly("coding-agent");
			verify(store, times(1)).saveMultiAgentSpec(any());
			verify(store, times(1)).saveAgentSpec(any());
		}

		@Test
		void refusesAnMultiAgentSpecWithADisconnectedAgent() throws IOException {
			writeMultiAgentSpec(sourceRoot.resolve("broken-spec"), "broken-spec", spec("alpha"),
					disconnectedAgent("beta"));

			List<MockMultipartFile> parts = partsUnder(sourceRoot, sourceRoot.resolve("broken-spec"));
			UploadAgentSpecsResponse response = upload(controller, parts, "broken-spec");

			assertThat(response.ok()).isFalse();
			assertThat(response.imported()).isEmpty();
			assertThat(response.failed()).hasSize(1);
			assertThat(response.failed().get(0).path()).isEqualTo("broken-spec");
			assertThat(response.failed().get(0).reason()).contains("not valid").contains("Ghost");
			verify(store, never()).saveMultiAgentSpec(any());
		}

	}

	@Nested
	class OneBadAgentDoesNotAbortTheFolder {

		@Test
		void importsTheGoodAgentAndReportsTheInvalidOne() throws IOException {
			storeSaves();
			writeSpec(sourceRoot.resolve("folder/good"), spec("good"));
			writeSpec(sourceRoot.resolve("folder/broken"), invalidSpec("broken"));
			// The user picked `folder`, so the parts are named relative to it.
			List<MockMultipartFile> parts = partsUnder(sourceRoot.resolve("folder"), sourceRoot.resolve("folder"));

			UploadAgentSpecsResponse response = upload(controller, parts, null);

			assertThat(response.ok()).isFalse();
			assertThat(response.imported()).extracting("name").containsExactly("good");
			assertThat(response.failed()).hasSize(1);
			assertThat(response.failed().get(0).path()).isEqualTo("broken");
			assertThat(response.failed().get(0).reason()).contains("output type");
			verify(store, times(1)).saveAgentSpec(any());
		}

		@Test
		void importsTheGoodAgentAndReportsTheOneWithADanglingType() throws IOException {
			storeSaves();
			writeSpec(sourceRoot.resolve("folder/good"), spec("good"));
			writeSpec(sourceRoot.resolve("folder/broken"), specWithDanglingInput("broken"));
			List<MockMultipartFile> parts = partsUnder(sourceRoot.resolve("folder"), sourceRoot.resolve("folder"));

			UploadAgentSpecsResponse response = upload(controller, parts, null);

			assertThat(response.ok()).isFalse();
			assertThat(response.imported()).extracting("name").containsExactly("good");
			assertThat(response.failed()).hasSize(1);
			assertThat(response.failed().get(0).path()).isEqualTo("broken");
			assertThat(response.failed().get(0).reason()).contains("not valid").contains("Ghost");
			verify(store, times(1)).saveAgentSpec(any());
		}

	}

	@Nested
	class UntrustedPathsStayInsideTheTempRoot {

		@Test
		void refusesTraversalAndAbsolutePathsAndWritesNothingOutside() throws IOException {
			storeSaves();
			writeSpec(sourceRoot.resolve("folder/okspec"), spec("okspec"));
			String probe = UUID.randomUUID().toString();
			Path passwd = Path.of("/etc/passwd");
			boolean passwdExisted = Files.exists(passwd);
			long passwdSize = passwdExisted ? Files.size(passwd) : -1;
			long passwdModified = passwdExisted ? Files.getLastModifiedTime(passwd).toMillis() : -1;

			List<MockMultipartFile> parts = new ArrayList<>(partsUnder(sourceRoot, sourceRoot.resolve("folder")));
			parts.add(raw("../../etc/embabel-smith-escape-" + probe + ".yml", "x"));
			parts.add(raw("/etc/passwd", "x"));
			parts.add(raw("folder/../../embabel-smith-escape-" + probe + ".txt", "x"));

			UploadAgentSpecsResponse response = upload(controller, parts, null);

			assertThat(response.ok()).isFalse();
			assertThat(response.failed()).extracting(UploadAgentSpecsResponse.Failed::reason)
				.allMatch((r) -> r.contains("escapes"));
			assertThat(response.imported()).extracting("name").containsExactly("okspec");
			verify(store, times(1)).saveAgentSpec(any());

			// The escape targets are where a disabled guard would actually have written:
			// /tmp/embabel-smith-escape-<probe>.txt (writable) and /etc/... (not).
			assertThat(Path.of(System.getProperty("java.io.tmpdir")).resolve("embabel-smith-escape-" + probe + ".txt"))
				.doesNotExist();
			assertThat(Path.of("/etc/embabel-smith-escape-" + probe + ".yml")).doesNotExist();
			assertThat(Files.exists(passwd)).isEqualTo(passwdExisted);
			if (passwdExisted) {
				assertThat(Files.size(passwd)).isEqualTo(passwdSize);
				assertThat(Files.getLastModifiedTime(passwd).toMillis()).isEqualTo(passwdModified);
			}
		}

	}

	@Nested
	class FailuresNameTheAgentAndNeverTheServer {

		/**
		 * The shape of an ordinary single-spec folder pick: every part is named
		 * {@code <picked folder>/...}, so stripping the prefix leaves the agent at the
		 * root of the materialized tree and it has no relative path of its own. The
		 * failure still has to name an agent the user can point at — its own spec name,
		 * since the manifest was read — rather than the root of a tree the user cannot
		 * see.
		 */
		@Test
		void reportsAFailureAtTheRootOfTheUploadByTheAgentNotByTheRoot() throws IOException {
			storeSaves();
			writeSpec(sourceRoot.resolve("incomplete-probe"), invalidSpec("probe"));
			List<MockMultipartFile> parts = partsUnder(sourceRoot, sourceRoot.resolve("incomplete-probe"));

			UploadAgentSpecsResponse response = upload(controller, parts, "incomplete-probe");

			assertThat(response.failed()).hasSize(1);
			assertThat(response.failed().get(0).path()).isNotEqualTo(".");
			assertThat(response.failed().get(0).path()).isEqualTo("probe");
			assertThat(response.failed().get(0).reason()).contains("output type");
		}

		/**
		 * A folder that is there but cannot be read — a manifest with no goal behind it.
		 * Nothing of the spec was read, so the report falls back to the folder the user
		 * picked, and the exception's own text (which names the file it failed on inside
		 * the server's temp directory) reaches the client with that directory removed.
		 */
		@Test
		void reportsAnUnreadableAgentAtTheRootWithoutTheServerTempDirectory() {
			String manifest = "name: probe\nversion: 1.0.0\n";
			List<MockMultipartFile> parts = List.of(raw("incomplete-probe/manifest.yml", manifest));

			UploadAgentSpecsResponse response = upload(controller, parts, "incomplete-probe");

			assertThat(response.failed()).hasSize(1);
			assertThat(response.failed().get(0).path()).isEqualTo("incomplete-probe");
			assertNoServerPath(response);
			assertThat(response.failed().get(0).reason()).contains("goal.yml");
			verify(store, never()).saveAgentSpec(any());
		}

		/**
		 * The same unreadable agent in a named subfolder, where the report already has a
		 * path of its own. The reason keeps naming the file that went wrong, as a path
		 * inside the upload rather than on the server.
		 */
		@Test
		void reportsAnUnreadableAgentInASubfolderByItsPathWithoutTheServerTempDirectory() {
			List<MockMultipartFile> parts = List.of(raw("beta/manifest.yml", "name: beta\nversion: 1.0.0\n"),
					raw("beta/notes.txt", "not a spec"));

			UploadAgentSpecsResponse response = upload(controller, parts, null);

			assertThat(response.failed()).hasSize(1);
			assertThat(response.failed().get(0).path()).isEqualTo("beta");
			assertNoServerPath(response);
			assertThat(response.failed().get(0).reason()).contains("beta/goal.yml");
			verify(store, never()).saveAgentSpec(any());
		}

		/**
		 * The temp root the controller created lives under the JVM's temp directory, so
		 * neither of those strings may appear anywhere in what the client is told.
		 */
		private void assertNoServerPath(UploadAgentSpecsResponse response) {
			assertThat(response.toString()).doesNotContain("embabel-smith-upload");
			assertThat(response.toString()).doesNotContain(Path.of(System.getProperty("java.io.tmpdir")).toString());
		}

	}

}
