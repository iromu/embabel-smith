/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.build;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.iromu.embabel.smith.builder.BuildOptions;
import org.iromu.embabel.smith.builder.BuildResult;
import org.iromu.embabel.smith.builder.blueprint.BlueprintLoader;
import org.iromu.embabel.smith.builder.blueprint.ProcessExtractor;
import org.iromu.embabel.smith.builder.core.BuildTarget;
import org.iromu.embabel.smith.builder.core.Candidate;
import org.iromu.embabel.smith.builder.core.Recommendation;
import org.iromu.embabel.smith.builder.core.SpecPromptCaller;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleState;
import org.iromu.embabel.smith.builder.publish.PublishResult;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.skill.Skill;
import org.iromu.embabel.smith.builder.skill.SkillBuildResult;
import org.iromu.embabel.smith.builder.skill.SkillScript;
import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpecManifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the Build pane: the endpoint gate, the input guards (exactly one of a
 * description and a docs path), the docs resolution with its optional extraction, the
 * target routing to the agent-spec or the skill builder, and delegation to each seam.
 */
class BuildControllerTest {

	@TempDir
	Path docs;

	private final BuildController.BuildFn neverBuilds = (desc, target, options, observer) -> {
		throw new AssertionError("must not build");
	};

	private final BuildController.SkillBuildFn neverBuildsSkill = (desc, target, options, observer) -> {
		throw new AssertionError("must not build a skill");
	};

	@Test
	void returnsStructuredErrorWhenNoEndpoint() {
		BuildController controller = new BuildController(this.neverBuilds, this.neverBuildsSkill,
				new ModelEndpointConfig("", "", "", ""), new BlueprintLoader(), extractor("unused"));
		BuildResponse response = controller
			.build(new BuildRequest("a summarizer", "folder:/tmp/out", null, null, null, null, null, null, null));
		assertThat(response.errorCode()).isEqualTo("MODEL_NOT_CONFIGURED");
		assertThat(response.error()).contains("No resolvable model endpoint");
		assertThat(response.status()).isEqualTo("BLOCKED");
	}

	@Test
	void returnsErrorWhenNoInput() {
		BuildController controller = new BuildController(this.neverBuilds, this.neverBuildsSkill, configured(),
				new BlueprintLoader(), extractor("unused"));
		BuildResponse response = controller
			.build(new BuildRequest("", "folder:/tmp/out", null, null, null, null, null, null, null));
		assertThat(response.error()).contains("No description");
	}

	@Test
	void refusesADescriptionAndADocsPathTogether() {
		BuildController controller = new BuildController(this.neverBuilds, this.neverBuildsSkill, configured(),
				new BlueprintLoader(), extractor("unused"));
		BuildResponse response = controller.build(new BuildRequest("a summarizer", "folder:/tmp/out", null, null, null,
				null, "/somewhere/docs", null, null));
		assertThat(response.error()).contains("not both");
	}

	@Test
	void refusesAnUnknownTarget() {
		BuildController controller = new BuildController(this.neverBuilds, this.neverBuildsSkill, configured(),
				new BlueprintLoader(), extractor("unused"));
		BuildResponse response = controller
			.build(new BuildRequest("a summarizer", "folder:/tmp/out", null, null, null, null, null, null, "widget"));
		assertThat(response.error()).contains("Unknown build target");
	}

	@Test
	void buildsWithoutPublishingWhenNoOutputSource() {
		AtomicReference<PublishTarget> seenTarget = new AtomicReference<>();
		BuildController controller = new BuildController((desc, target, options, observer) -> {
			seenTarget.set(target);
			return BuildResult.built("summarizer", 1.0, null,
					new LifecycleMetadata("hash", 1.0, LifecycleState.ACTIVE, "now"), null);
		}, this.neverBuildsSkill, configured(), new BlueprintLoader(), extractor("unused"));
		BuildResponse response = controller
			.build(new BuildRequest("a summarizer", "", null, null, null, null, null, null, null));
		assertThat(response.status()).isEqualTo("BUILT");
		assertThat(seenTarget.get()).isNull();
	}

	@Test
	void buildsAndReturnsReportWhenConfigured() {
		AtomicReference<PublishTarget> seenTarget = new AtomicReference<>();
		AtomicReference<BuildOptions> seenOptions = new AtomicReference<>();
		BuildController controller = new BuildController((desc, target, options, observer) -> {
			seenTarget.set(target);
			seenOptions.set(options);
			return BuildResult.built("summarizer", 1.0, null,
					new LifecycleMetadata("hash", 1.0, LifecycleState.ACTIVE, "now"),
					new PublishResult("/tmp/out/summarizer", false));
		}, this.neverBuildsSkill, configured(), new BlueprintLoader(), extractor("unused"));
		BuildResponse response = controller
			.build(new BuildRequest("a summarizer", "folder:/tmp/out", 5, true, false, null, null, null, null));
		assertThat(response.status()).isEqualTo("BUILT");
		assertThat(response.specName()).isEqualTo("summarizer");
		assertThat(response.score()).isEqualTo(1.0);
		assertThat(response.published().location()).isEqualTo("/tmp/out/summarizer");
		assertThat(response.lift()).isNull();
		assertThat(seenTarget.get().type()).isEqualTo(PublishTarget.Type.FOLDER);
		assertThat(seenOptions.get().maxRefine()).isEqualTo(5);
		assertThat(seenOptions.get().overwrite()).isTrue();
		assertThat(seenOptions.get().target()).isEqualTo(BuildTarget.AGENT_SPEC);
	}

	@Test
	void carriesTheBuiltSpecOnTheResponse() {
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("summarizer", "1.0.0"), null, List.of(), List.of());
		BuildController controller = new BuildController(
				(desc, target, options, observer) -> BuildResult.built("summarizer", 1.0, null, null, null)
					.withBuiltSpec(spec),
				this.neverBuildsSkill, configured(), new BlueprintLoader(), extractor("unused"));
		BuildResponse response = controller
			.build(new BuildRequest("a summarizer", "", null, null, null, null, null, null, null));
		assertThat(response.spec()).isSameAs(spec);
		assertThat(response.multiAgentSpec()).isNull();
	}

	@Test
	void carriesTheBuiltMultiAgentSpecOnTheResponse() {
		MultiAgentSpec multiAgentSpec = new MultiAgentSpec(
				new MultiAgentSpecManifest("intake-process", "1.0.0", List.of()), List.of());
		BuildController controller = new BuildController(
				(desc, target, options, observer) -> BuildResult.built("intake-process", 1.0, null, null, null)
					.withBuiltMultiAgentSpec(multiAgentSpec),
				this.neverBuildsSkill, configured(), new BlueprintLoader(), extractor("unused"));
		BuildResponse response = controller
			.build(new BuildRequest("an intake process", "", null, null, null, null, null, null, null));
		assertThat(response.multiAgentSpec()).isSameAs(multiAgentSpec);
		assertThat(response.spec()).isNull();
	}

	@Test
	void carriesBothCandidatesAndNamesTheRecommended() {
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("summarizer", "1.0.0"), null, List.of(), List.of());
		MultiAgentSpec multiAgentSpec = new MultiAgentSpec(
				new MultiAgentSpecManifest("intake-process", "1.0.0", List.of()), List.of());
		Recommendation recommendation = Recommendation.choose(Candidate.singleAgent("summarizer", 0.5),
				Candidate.multiAgent("intake-process", true, 0.9), null);
		BuildController controller = new BuildController(
				(desc, target, options, observer) -> BuildResult
					.built("intake-process", 0.9, null, null, null, recommendation)
					.withBuiltSpec(spec)
					.withBuiltMultiAgentSpec(multiAgentSpec),
				this.neverBuildsSkill, configured(), new BlueprintLoader(), extractor("unused"));
		BuildResponse response = controller
			.build(new BuildRequest("an intake process", "", null, null, null, null, null, null, null));
		assertThat(response.spec()).isSameAs(spec);
		assertThat(response.multiAgentSpec()).isSameAs(multiAgentSpec);
		assertThat(response.recommended()).isEqualTo("multi-agent-spec");
	}

	@Test
	void reportsBlockedBuild() {
		BuildController controller = new BuildController(
				(desc, target, options, observer) -> BuildResult.blocked("eval", "summarizer",
						List.of("score below gate"), 0.5, null, null),
				this.neverBuildsSkill, configured(), new BlueprintLoader(), extractor("unused"));
		BuildResponse response = controller
			.build(new BuildRequest("a summarizer", "folder:/tmp/out", null, null, null, null, null, null, null));
		assertThat(response.status()).isEqualTo("BLOCKED");
		assertThat(response.stage()).isEqualTo("eval");
		assertThat(response.issues()).contains("score below gate");
	}

	@Test
	void buildsFromADocsDirectoryWithoutExtracting() throws IOException {
		Files.writeString(this.docs.resolve("process.md"), "The intake process runs daily.");
		AtomicReference<String> seenDescription = new AtomicReference<>();
		BuildController controller = new BuildController((desc, target, options, observer) -> {
			seenDescription.set(desc);
			return BuildResult.built("from-docs", 1.0, null, null, null);
		}, this.neverBuildsSkill, configured(), new BlueprintLoader(), extractor("unused"));

		BuildResponse response = controller
			.build(new BuildRequest(null, "folder:/tmp/out", null, null, null, null, this.docs.toString(), null, null));

		assertThat(response.status()).isEqualTo("BUILT");
		assertThat(seenDescription.get()).contains("--- process.md ---").contains("The intake process runs daily.");
	}

	@Test
	void extractsTheProcessFromTheDocsWhenAsked() throws IOException {
		Files.writeString(this.docs.resolve("process.md"), "The intake process runs daily.");
		AtomicReference<String> seenUser = new AtomicReference<>();
		SpecPromptCaller caller = (system, user) -> {
			seenUser.set(user);
			return "The extracted process.";
		};
		AtomicReference<String> seenDescription = new AtomicReference<>();
		BuildController controller = new BuildController((desc, target, options, observer) -> {
			seenDescription.set(desc);
			return BuildResult.built("extracted", 1.0, null, null, null);
		}, this.neverBuildsSkill, configured(), new BlueprintLoader(), extractor(caller));

		BuildResponse response = controller
			.build(new BuildRequest(null, "folder:/tmp/out", null, null, null, null, this.docs.toString(), true, null));

		assertThat(response.status()).isEqualTo("BUILT");
		assertThat(seenDescription.get()).isEqualTo("The extracted process.");
		assertThat(seenUser.get()).contains("The intake process runs daily.");
	}

	@Test
	void routesTheSkillTargetToTheSkillBuilderAndCarriesTheLift() {
		AtomicReference<BuildOptions> seenOptions = new AtomicReference<>();
		AtomicReference<String> seenDescription = new AtomicReference<>();
		BuildController controller = new BuildController(this.neverBuilds, (desc, target, options, observer) -> {
			seenDescription.set(desc);
			seenOptions.set(options);
			return new SkillBuildResult(BuildResult.Status.BUILT, "done", "intake-skill",
					new Skill("intake-skill", "An intake skill.", "## Workflow\n1. do it\n",
							List.of(SkillScript.of("scripts/check.js", "print('ok');\n"))),
					0.8, 0.6, 0.2, List.of(), List.of(), null,
					new LifecycleMetadata("hash", 0.8, LifecycleState.ACTIVE, "now"),
					new PublishResult("/tmp/out/intake-skill", false), null);
		}, configured(), new BlueprintLoader(), extractor("unused"));

		BuildResponse response = controller.build(
				new BuildRequest("an intake process", "folder:/tmp/out", null, null, null, "gpt", null, null, "skill"));

		assertThat(response.status()).isEqualTo("BUILT");
		assertThat(response.specName()).isEqualTo("intake-skill");
		assertThat(response.lift()).isEqualTo(0.2);
		assertThat(response.withPassRate()).isEqualTo(0.8);
		assertThat(response.withoutPassRate()).isEqualTo(0.6);
		assertThat(response.score()).isNull();
		// The built spec itself rides the response: the SKILL.md and its script, so the
		// surface can show the artifact and not only the scores.
		assertThat(response.skill()).isNotNull();
		assertThat(response.skill().name()).isEqualTo("intake-skill");
		assertThat(response.skill().skillMd()).contains("## Workflow");
		assertThat(response.skill().scripts()).singleElement()
			.extracting(BuildResponse.SkillScriptFile::path)
			.isEqualTo("scripts/check.js");
		assertThat(seenDescription.get()).isEqualTo("an intake process");
		assertThat(seenOptions.get().target()).isEqualTo(BuildTarget.SKILL);
		assertThat(seenOptions.get().model()).isEqualTo("gpt");
	}

	@Test
	void reportsASkillBuildAsBlockedAtItsStage() {
		BuildController controller = new BuildController(this.neverBuilds,
				(desc, target, options, observer) -> SkillBuildResult.blocked("inspect", "intake-skill",
						List.of("the SKILL.md names a missing script"), null, null),
				configured(), new BlueprintLoader(), extractor("unused"));

		BuildResponse response = controller.build(
				new BuildRequest("an intake process", "folder:/tmp/out", null, null, null, null, null, null, "skill"));

		assertThat(response.status()).isEqualTo("BLOCKED");
		assertThat(response.stage()).isEqualTo("inspect");
		assertThat(response.specName()).isEqualTo("intake-skill");
		assertThat(response.issues()).contains("the SKILL.md names a missing script");
	}

	private static ProcessExtractor extractor(SpecPromptCaller caller) {
		return new ProcessExtractor(caller, "template");
	}

	private static ProcessExtractor extractor(String unused) {
		return extractor((system, user) -> unused);
	}

	private static ModelEndpointConfig configured() {
		return new ModelEndpointConfig("http://localhost:4000", "key", "gpt", "gpt");
	}

}
