/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.agent.spi.support.RegistryToolGroupResolver;
import com.embabel.smith.builder.cli.BuildFlow;
import com.embabel.smith.builder.core.AgentSpecGenerator;
import com.embabel.smith.builder.core.AgentSpecRef;
import com.embabel.smith.builder.core.BuilderAgent;
import com.embabel.smith.builder.core.CompiledDraft;
import com.embabel.smith.builder.core.GenerationTechnique;
import com.embabel.smith.builder.core.SingleShotAgentSpecGenerator;
import com.embabel.smith.builder.core.ValidatedDraft;
import com.embabel.smith.builder.eval.EvalTask;
import com.embabel.smith.builder.eval.HarnessAgentSpecGenerator;
import com.embabel.smith.builder.eval.InvokerFactory;
import com.embabel.smith.builder.eval.PackDrivenAgentSpecGenerator;
import com.embabel.smith.builder.eval.PromptRewriter;
import com.embabel.smith.builder.publish.PublishTarget;
import com.embabel.smith.builder.tools.ToolGroups;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The deterministic gates are the same sequence whichever flow issued the generation
 * call. Each case compares the recorded gate list <em>and</em> the pair of results: the
 * security scan, lifecycle stamp and publish are built inside {@code BuilderService}, so
 * they leave no entry in the list a recorder could see.
 *
 * @author Ivan Rodriguez
 */
class FlowGateParityTest {

	private static final List<EvalTask> TASKS = List.of(new EvalTask("runs", "in", "output"));

	private static final String PASS = "output: fine";

	private static final String FAIL = "nothing the eval accepts";

	/**
	 * The answer both flows are given, valid by the shape {@code DualCandidateBuildTest}
	 * builds in memory, so the write step's re-validation passes and the build reaches
	 * the later gates.
	 */
	private static final String DRAFTED = """
			{
			  "manifest": { "name": "parity-pack", "version": "1.0.0" },
			  "goal": {
			    "stepType": "goal", "name": "explained", "outputTypeName": "BackgroundMessage",
			    "description": "The explanation was produced", "export": true
			  },
			  "steps": [
			    {
			      "stepType": "action", "name": "say", "inputTypeNames": ["UserInput"],
			      "outputTypeName": "BackgroundMessage", "description": "Says it",
			      "prompt": "Explain: {{userInput}}", "toolGroups": []
			    }
			  ]
			}""";

	/**
	 * The same pack naming a type nothing produces, so validation is the gate that stops
	 * it.
	 */
	private static final String DANGLING = DRAFTED.replace("BackgroundMessage", "NonExistentType");

	@TempDir
	Path tmp;

	@Test
	void bothFlowsRunTheSameGatesInTheSameOrderOnABuildThatFinishes() {
		Run java = buildBy(BuildFlow.JAVA, scratch("java"), library("java"), DRAFTED, PASS);
		Run pack = buildBy(BuildFlow.PACK, scratch("pack"), library("pack"), DRAFTED, PASS);

		assertThat(java.gates).as("the gates the Java flow ran")
			.containsExactly("generate", "validate", "write", "eval");
		assertThat(pack.gates).as("the gates the pack flow ran, identical").isEqualTo(java.gates);
		assertThat(java.result.isBuilt()).as(() -> java.result.report()).isTrue();
		assertThat(pack.result.isBuilt()).as(() -> pack.result.report()).isTrue();

		// The three gates no test can inject: the scan report, the lifecycle stamp and
		// the publish result are only populated once their gate ran.
		assertThat(pack.result.scan()).as("security scan ran on the pack flow as on the Java one")
			.isEqualTo(java.result.scan());
		assertThat(pack.result.lifecycle().state()).isEqualTo(java.result.lifecycle().state());
		assertThat(pack.result.published().pushed()).isEqualTo(java.result.published().pushed());
		assertThat(Path.of(pack.result.published().location()).resolve("lifecycle.yml")).isRegularFile();
		assertThat(Path.of(java.result.published().location()).resolve("lifecycle.yml")).isRegularFile();
	}

	@Test
	void bothFlowsStopAtTheSameGateWhenTheDraftIsInvalid() {
		Run java = buildBy(BuildFlow.JAVA, scratch("java"), library("java"), DANGLING, PASS);
		Run pack = buildBy(BuildFlow.PACK, scratch("pack"), library("pack"), DANGLING, PASS);

		assertThat(pack.gates).as("same gates, same order")
			.isEqualTo(java.gates)
			.containsExactly("generate", "validate");
		assertThat(java.result.isBuilt()).isFalse();
		assertThat(pack.result.stage()).isEqualTo(java.result.stage()).isEqualTo("build");
		assertThat(pack.result.issues()).isEqualTo(java.result.issues());
		assertThat(library("java")).doesNotExist();
		assertThat(library("pack")).doesNotExist();
	}

	/**
	 * The refinement loop is the same loop whoever issued the generation call, so the
	 * repeated eval entries are equal rather than merely both present.
	 */
	@Test
	void bothFlowsStopAtTheSameGateBelowTheScoreGate() {
		Run java = buildBy(BuildFlow.JAVA, scratch("java"), library("java"), DRAFTED, FAIL);
		Run pack = buildBy(BuildFlow.PACK, scratch("pack"), library("pack"), DRAFTED, FAIL);

		assertThat(java.gates).as("the refinement loop ran the same rounds on both flows")
			.isEqualTo(pack.gates)
			.startsWith("generate", "validate", "write", "eval");
		assertThat(pack.result.stage()).isEqualTo(java.result.stage()).isEqualTo("eval");
		assertThat(pack.result.score()).isEqualTo(java.result.score());
		assertThat(library("java")).doesNotExist();
		assertThat(library("pack")).doesNotExist();
	}

	/** The publish collision is the last gate, the one furthest from the flow flag. */
	@Test
	void bothFlowsStopAtTheSameGateOnAPublishCollision() {
		buildBy(BuildFlow.JAVA, scratch("java"), library("java"), DRAFTED, PASS);
		Run java = buildBy(BuildFlow.JAVA, scratch("java"), library("java"), DRAFTED, PASS);
		buildBy(BuildFlow.PACK, scratch("pack"), library("pack"), DRAFTED, PASS);
		Run pack = buildBy(BuildFlow.PACK, scratch("pack"), library("pack"), DRAFTED, PASS);

		assertThat(pack.gates).as("every gate up to publish ran again, in the same order")
			.isEqualTo(java.gates)
			.containsExactly("generate", "validate", "write", "eval");
		assertThat(java.result.isBuilt()).isFalse();
		assertThat(pack.result.stage()).isEqualTo(java.result.stage()).isEqualTo("publish");
		// The published name is the drafted pack's, not the builder pack's: the flow does
		// not get to rename what it generated.
		assertThat(pack.result.packName()).isEqualTo(java.result.packName()).isEqualTo("parity-pack");
	}

	// --- wiring -------------------------------------------------------------

	/**
	 * The harness driver runs the validator itself, so a dangling type is a finding the
	 * draft already carries when it leaves generate: same refusal, one fewer recorded
	 * gate. The issues are compared by what they name, not by wording — one list is the
	 * validator's, the other the driver's restatement of it.
	 */
	@Test
	void theHarnessFlowIsBlockedWhereTheJavaFlowIsBlocked() {
		Run java = buildBy(BuildFlow.JAVA, scratch("java"), library("java"), DRAFTED, PASS);
		Run harness = buildBy(BuildFlow.HARNESS, scratch("harness"), library("harness"), DRAFTED, PASS);

		assertThat(harness.gates).as("the gates the harness flow ran on a draft that finishes")
			.isEqualTo(java.gates)
			.containsExactly("generate", "validate", "write", "eval");
		assertThat(harness.result.isBuilt()).as(() -> harness.result.report()).isTrue();
		assertThat(harness.result.packName()).isEqualTo(java.result.packName());
		assertThat(Path.of(harness.result.published().location()).resolve("lifecycle.yml")).isRegularFile();

		Run javaBlocked = buildBy(BuildFlow.JAVA, scratch("java-blocked"), library("java-blocked"), DANGLING, PASS);
		Run harnessBlocked = buildBy(BuildFlow.HARNESS, scratch("harness-blocked"), library("harness-blocked"),
				DANGLING, PASS);

		assertThat(harnessBlocked.result.isBuilt()).as(() -> harnessBlocked.result.report()).isFalse();
		assertThat(harnessBlocked.result.stage()).as("the same stage the Java flow stops at")
			.isEqualTo(javaBlocked.result.stage())
			.isEqualTo("build");
		assertThat(harnessBlocked.result.issues()).as("and both name the defect, whoever ran the validator")
			.isNotEmpty()
			.anyMatch((issue) -> issue.contains("NonExistentType"));
		assertThat(javaBlocked.result.issues()).anyMatch((issue) -> issue.contains("NonExistentType"));
		assertThat(javaBlocked.gates).containsExactly("generate", "validate");
		assertThat(harnessBlocked.gates).as("the separate validate gate never ran — the check came with the draft")
			.containsExactly("generate");
		assertThat(library("harness-blocked")).as("nothing published, as nothing was published on the Java flow")
			.doesNotExist();
	}

	@Test
	void theHarnessFlowStopsAtTheLaterGatesWhereTheJavaFlowStops() {
		Run java = buildBy(BuildFlow.JAVA, scratch("java"), library("java"), DRAFTED, FAIL);
		Run harness = buildBy(BuildFlow.HARNESS, scratch("harness"), library("harness"), DRAFTED, FAIL);

		assertThat(harness.gates).as("the refinement loop ran the same rounds on both flows").isEqualTo(java.gates);
		assertThat(harness.result.stage()).isEqualTo(java.result.stage()).isEqualTo("eval");
		assertThat(harness.result.score()).isEqualTo(java.result.score());
		assertThat(library("harness")).doesNotExist();

		buildBy(BuildFlow.JAVA, scratch("java-twice"), library("java-twice"), DRAFTED, PASS);
		Run javaAgain = buildBy(BuildFlow.JAVA, scratch("java-twice"), library("java-twice"), DRAFTED, PASS);
		buildBy(BuildFlow.HARNESS, scratch("harness-twice"), library("harness-twice"), DRAFTED, PASS);
		Run harnessAgain = buildBy(BuildFlow.HARNESS, scratch("harness-twice"), library("harness-twice"), DRAFTED,
				PASS);

		assertThat(harnessAgain.gates).as("every gate up to publish ran again, in the same order")
			.isEqualTo(javaAgain.gates);
		assertThat(harnessAgain.result.stage()).as("the collision is the publish gate, not the flow")
			.isEqualTo(javaAgain.result.stage())
			.isEqualTo("publish");
		assertThat(harnessAgain.result.packName()).isEqualTo(javaAgain.result.packName()).isEqualTo("parity-pack");
	}

	// --- wiring -------------------------------------------------------------

	private record Run(List<String> gates, BuildResult result) {

	}

	/**
	 * One build driven by one flow, with the model replaced at whichever seam that flow
	 * uses.
	 * @param flow the flow to drive
	 * @param scratch where the build writes its candidate
	 * @param library the folder it publishes to
	 * @param drafted the text the generation step's answer carries
	 * @param evalAnswer the text the eval run's answer carries
	 * @return the gates the build recorded and the result it reported
	 */
	private Run buildBy(BuildFlow flow, Path scratch, Path library, String drafted, String evalAnswer) {
		Recorder recorder = new Recorder();
		InvokerFactory evalInvokers = (pack) -> {
			recorder.gate("eval");
			return (input) -> evalAnswer;
		};
		InvokerFactory packInvokers = (pack) -> (input) -> drafted;
		AgentSpecGenerator generator;
		if (flow == BuildFlow.PACK) {
			generator = new PackDrivenAgentSpecGenerator(packInvokers, PackDrivenAgentSpecGenerator.builderPack());
		}
		else if (flow == BuildFlow.HARNESS) {
			// The four roles builder-harness's three steps declare, offered by a registry
			// of the production recipe: the deploy-time role check is the only part of
			// this flow that reads a platform, and it reads the roles, not the tools.
			generator = new HarnessAgentSpecGenerator(packInvokers, platformOffering(HARNESS_ROLES));
		}
		else {
			generator = new SingleShotAgentSpecGenerator((system, user) -> drafted,
					SingleShotAgentSpecGenerator.defaultPrompt());
		}
		PromptRewriter rewriter = (current, feedback) -> current;
		BuilderService service = new BuilderService(
				new RecordingBuilderAgent(Map.of(GenerationTechnique.SINGLE_SHOT, generator), scratch.toString(),
						recorder),
				evalInvokers, rewriter, TASKS);

		BuildResult result = service.build("Explain what changed", PublishTarget.parse("folder:" + library),
				BuildOptions.defaults());
		return new Run(List.copyOf(recorder.gates), result);
	}

	private Path scratch(String name) {
		return this.tmp.resolve(name).resolve("scratch");
	}

	/** The roles {@code builder-harness}'s three steps declare between them. */
	private static final List<String> HARNESS_ROLES = List.of("blueprint", "library", "validate", "security");

	private static AgentPlatform platformOffering(List<String> roles) {
		// A real registry rather than a mock: the harness deploy's role check reads the
		// group
		// names only, so the production recipe needs no tools behind it. Nothing calls a
		// model.
		var resolver = new RegistryToolGroupResolver("flow-gate-parity",
				roles.stream().map((role) -> ToolGroups.ofTools(role, "The " + role + " group", List.of())).toList());
		AgentPlatform platform = mock(AgentPlatform.class);
		when(platform.getToolGroupResolver()).thenReturn(resolver);
		return platform;
	}

	private Path library(String name) {
		return this.tmp.resolve(name).resolve("library");
	}

	private static final class Recorder {

		private final List<String> gates = new ArrayList<>();

		void gate(String gate) {
			this.gates.add(gate);
		}

	}

	/**
	 * The real {@code BuilderAgent} with its stages noted as they run — every call goes
	 * to {@code super}, so the validation, the write and the write's re-validation are
	 * shipped.
	 */
	private static final class RecordingBuilderAgent extends BuilderAgent {

		private final Recorder recorder;

		RecordingBuilderAgent(Map<GenerationTechnique, AgentSpecGenerator> generators, String outputDir,
				Recorder recorder) {
			super(generators, outputDir);
			this.recorder = recorder;
		}

		@Override
		public CompiledDraft compileFromDescription(UserInput description, GenerationTechnique technique,
				String model) {
			this.recorder.gate("generate");
			return super.compileFromDescription(description, technique, model);
		}

		@Override
		public ValidatedDraft validateDraft(CompiledDraft draft) {
			this.recorder.gate("validate");
			return super.validateDraft(draft);
		}

		@Override
		public AgentSpecRef writeAgentSpec(ValidatedDraft draft) {
			this.recorder.gate("write");
			return super.writeAgentSpec(draft);
		}

	}

}
