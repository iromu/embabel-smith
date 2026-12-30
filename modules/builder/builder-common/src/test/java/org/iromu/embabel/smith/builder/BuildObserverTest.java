/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.iromu.embabel.smith.builder.core.AgentSpecGenerator;
import org.iromu.embabel.smith.builder.core.MultiAgentSpecDraft;
import org.iromu.embabel.smith.builder.core.MultiAgentSpecGenerator;
import org.iromu.embabel.smith.builder.core.BuilderAgent;
import org.iromu.embabel.smith.builder.core.CompiledDraft;
import org.iromu.embabel.smith.builder.eval.MultiAgentSpecInvokerFactory;
import org.iromu.embabel.smith.builder.eval.EvalTask;
import org.iromu.embabel.smith.builder.eval.InvokerFactory;
import org.iromu.embabel.smith.builder.eval.PromptRewriter;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

// The build as the stream shows it: every stage announces its motion, the draft and the
// process announce their shape, the eval rounds announce their scores, and a blocked build
// says where it stopped — all without changing what the build itself does.
class BuildObserverTest {

	private static final List<EvalTask> TASKS = List.of(new EvalTask("runs", "the input", "output"));

	private static final String PASS = "output: fine";

	private static final String FAIL = "nothing the eval accepts";

	@TempDir
	Path tmp;

	@Test
	void theBuildAnnouncesItsStagesAndWhatTheyAreDoing() {
		var recording = new RecordingObserver();
		BuildResult result = service(PASS, PASS, scratch()).build("run the process",
				PublishTarget.parse("folder:" + library()), BuildOptions.defaults(), recording);

		assertThat(result.isBuilt()).as(() -> result.report()).isTrue();
		assertThat(recording.stages).containsSubsequence("compile started", "compile done", "validate started",
				"validate done", "write-spec started", "write-spec done", "generate-process started",
				"generate-process done", "evaluate started", "evaluate done", "score started", "score done",
				"security started", "security done", "stamp started", "stamp done", "publish started", "publish done");
		assertThat(recording.events).anyMatch(
				(e) -> e.contains("draft 'trading-spec'") && e.contains("goal 'explain'") && e.contains("steps: say"));
		assertThat(recording.events).anyMatch((e) -> e.contains("process 'trading': agents research, decision"));
		assertThat(recording.events).anyMatch((e) -> e.contains("round 1: score"));
		assertThat(recording.events).anyMatch((e) -> e.contains("recommending"));
		assertThat(recording.events).anyMatch((e) -> e.contains("scan "));
		assertThat(recording.events).anyMatch((e) -> e.startsWith("publish: published '"));
	}

	@Test
	void aDescriptionWithIssuesBlocksBeforeTheDraftIsShaped() {
		var recording = new RecordingObserver();
		AgentSpecGenerator troubled = (description) -> new CompiledDraft("trading-spec", spec(),
				List.of("the description is ambiguous"));
		BuildResult result = serviceWith(troubled, PASS, scratch()).build("run the process",
				PublishTarget.parse("folder:" + library()), BuildOptions.defaults(), recording);

		assertThat(result.isBuilt()).isFalse();
		assertThat(recording.events).anyMatch((e) -> e.contains("the description produced issues"));
		assertThat(recording.stages).doesNotContain("validate started");
	}

	@Test
	void aBuildBelowTheGateAnnouncesWhereItStopped() {
		var recording = new RecordingObserver();
		BuildResult result = service(FAIL, FAIL, scratch()).build("run the process",
				PublishTarget.parse("folder:" + library()), BuildOptions.defaults(), recording);

		assertThat(result.isBuilt()).isFalse();
		assertThat(result.stage()).isEqualTo("eval");
		assertThat(recording.events).anyMatch((e) -> e.contains("below the eval gate"));
		assertThat(recording.stages).doesNotContain("publish started");
	}

	// --- wiring -------------------------------------------------------------

	private BuilderService service(String specOutput, String processOutput, Path scratch) {
		return serviceWith((description) -> new CompiledDraft("trading-spec", spec(), List.of()), specOutput, scratch);
	}

	private BuilderService serviceWith(AgentSpecGenerator specGenerator, String processOutput, Path scratch) {
		InvokerFactory invokers = (spec) -> (input) -> processOutput;
		MultiAgentSpecInvokerFactory multiAgentSpecInvokers = (multiAgentSpec) -> (input) -> processOutput;
		PromptRewriter rewriter = (current, feedback) -> current;
		MultiAgentSpecGenerator multiAgentSpecGenerator = (description) -> new MultiAgentSpecDraft("trading",
				soundProcess(), List.of());
		return new BuilderService(new BuilderAgent(specGenerator, scratch.toString()), invokers, multiAgentSpecInvokers,
				multiAgentSpecGenerator, rewriter, TASKS);
	}

	private Path library() {
		return this.tmp.resolve("library");
	}

	private Path scratch() {
		return this.tmp.resolve("scratch");
	}

	// --- candidates ---------------------------------------------------------

	private static AgentSpec spec() {
		GoalStepSpec goal = GoalStepSpec.exportedGoal("explain", "the explainer", "BackgroundMessage");
		ActionStepSpec say = ActionStepSpec.action("say", "Say it", List.of("UserInput"), "BackgroundMessage",
				"Repeat: {{userInput}}");
		return new AgentSpec(new AgentSpecManifest("trading-spec", "1.0.0"), goal, List.of(say), List.of());
	}

	private static MultiAgentSpec soundProcess() {
		return new MultiAgentSpec("trading",
				List.of(agent("research", "research_goal", "MarketReport", List.of("UserInput"), "analyze_market",
						"Analyse {{userInput}}"),
						agent("decision", "decision_goal", "FinalDecision", List.of("MarketReport"), "decide",
								"Decide on {{marketReport}}")));
	}

	private static AgentSpec agent(String name, String goalName, String goalOutput, List<String> stepInputs,
			String stepName, String prompt) {
		List<DynamicTypeDef> declared = new ArrayList<>();
		for (String input : stepInputs) {
			if (!"UserInput".equals(input)) {
				declared.add(type(input));
			}
		}
		declared.add(type(goalOutput));
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"),
				GoalStepSpec.exportedGoal(goalName, "the " + goalName + " output", goalOutput),
				List.of(ActionStepSpec.action(stepName, "the step", stepInputs, goalOutput, prompt)), declared);
	}

	private static DynamicTypeDef type(String name) {
		return new DynamicTypeDef(name, "the " + name + " data",
				List.of(new PropertyDef("content", "string", "payload")), List.of(), true);
	}

	/**
	 * The observer as the stream's frames read it: one line per stage motion, one per
	 * detail.
	 */
	private static final class RecordingObserver implements BuildObserver {

		private final List<String> stages = new ArrayList<>();

		private final List<String> events = new ArrayList<>();

		@Override
		public void stage(String stage, StageState state, long elapsedMillis) {
			this.stages.add(stage + " " + state.name().toLowerCase(Locale.ROOT));
		}

		@Override
		public void event(String kind, String message) {
			this.events.add(kind + ": " + message);
		}

	}

}
