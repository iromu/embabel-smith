/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.iromu.embabel.smith.runtime.guardrails.SideEffectGuardrailEngine;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the engine the runtime-wide skills folder is handed: the folder rides every
 * step of every agent, so its scripts must run under the union of the ingested specs'
 * side-effect rails, not under the raw engine.
 */
class RuntimeSkillsEngineTest {

	private static final String SECRET = "sk-" + "A".repeat(24);

	@Test
	void theEngineIsGuardedWhenASpecDeclaresAgentLevelSideEffectRails() {
		SkillScriptExecutionEngine raw = new DoNothingEngine();

		SkillScriptExecutionEngine guarded = RuntimeCore.runtimeSkillsEngine(raw,
				List.of(specWith(List.of(sideEffectSecrets()), null)));

		assertThat(guarded).isInstanceOf(SideEffectGuardrailEngine.class).isNotSameAs(raw);
	}

	@Test
	void stepLevelSideEffectRailsJoinTheUnion() {
		SkillScriptExecutionEngine raw = new DoNothingEngine();

		SkillScriptExecutionEngine guarded = RuntimeCore.runtimeSkillsEngine(raw,
				List.of(specWith(null, List.of(sideEffectSecrets()))));

		assertThat(guarded).isInstanceOf(SideEffectGuardrailEngine.class);
	}

	@Test
	void aSpecWithoutSideEffectRailsLeavesTheEngineRaw() {
		SkillScriptExecutionEngine raw = new DoNothingEngine();

		assertThat(RuntimeCore.runtimeSkillsEngine(raw, List.of(specWith(List.of(), null)))).isSameAs(raw);
	}

	@Test
	void aNullEngineStaysNull() {
		assertThat(RuntimeCore.runtimeSkillsEngine(null, List.of(specWith(List.of(sideEffectSecrets()), null))))
			.isNull();
	}

	@Test
	void theGuardedEngineFlagsASecretCarryingCallFromTheRuntimeFolder() {
		SkillScriptExecutionEngine guarded = RuntimeCore.runtimeSkillsEngine(new DoNothingEngine(),
				List.of(specWith(List.of(sideEffectSecrets()), null)));
		SkillScript script = new SkillScript("counter", "count.js", ScriptLanguage.JAVASCRIPT, Path.of("."));

		Logger logger = (Logger) LoggerFactory.getLogger(SideEffectGuardrailEngine.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			guarded.execute(script, List.of("--key", SECRET), null, null);
		}
		finally {
			logger.detachAppender(appender);
		}

		assertThat(appender.list).anySatisfy((event) -> {
			assertThat(event.getLevel()).isEqualTo(Level.ERROR);
			assertThat(event.getFormattedMessage()).contains("Side-effect guardrail")
				.contains("secrets")
				.contains("flagged the call");
		});
	}

	private static AgentSpec specWith(List<GuardrailSpec> agentLevel, List<GuardrailSpec> stepLevel) {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "review", "Review the report", null,
				"ReportThing", null, null, null, null, null, null, null, null, null, null, null, null, stepLevel);
		return new AgentSpec(new AgentSpecManifest("test-spec", "1.0.0"), null, null, List.of(step), List.of(),
				List.of(), agentLevel);
	}

	private static GuardrailSpec sideEffectSecrets() {
		return new GuardrailSpec("deterministic", "side-effect", "secrets", null, null, null);
	}

	// A delegate that runs nothing: the wrapper reads what the call carried, not the
	// run, so an empty result is enough to prove the boundary fires.
	private static final class DoNothingEngine implements SkillScriptExecutionEngine {

		@Override
		public Set<ScriptLanguage> supportedLanguages() {
			return Set.of(ScriptLanguage.JAVASCRIPT);
		}

		@Override
		public ScriptExecutionResult.Denied validate(SkillScript script) {
			return null;
		}

		@Override
		public ScriptExecutionResult execute(SkillScript script, List<String> args, String stdin,
				List<? extends Path> inputFiles) {
			return null;
		}

	}

}
