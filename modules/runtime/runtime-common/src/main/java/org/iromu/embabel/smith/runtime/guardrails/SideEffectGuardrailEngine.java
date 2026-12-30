/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.embabel.agent.api.validation.guardrails.AssistantMessageGuardRail;
import com.embabel.agent.core.Blackboard;
import com.embabel.agent.core.support.InMemoryBlackboard;
import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import com.embabel.common.core.validation.ValidationError;
import com.embabel.common.core.validation.ValidationResult;
import com.embabel.common.core.validation.ValidationSeverity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Enforces a spec's side-effect guardrails at the skill-script execution engine, the one
 * tool-call boundary a Java host controls: the platform builds ToolCallInspectors
 * internally per step, so a side-effect declaration never reaches one. A side effect is
 * irreversible and the preventive seam is out of a host's reach, so a detection is
 * disclosed in the log, not refused: the call runs and the violation is named.
 *
 * @author Ivan Rodriguez
 */
public final class SideEffectGuardrailEngine implements SkillScriptExecutionEngine {

	private static final Logger log = LoggerFactory.getLogger(SideEffectGuardrailEngine.class);

	private final SkillScriptExecutionEngine delegate;

	private final List<AssistantMessageGuardRail> rails;

	// The side-effect rails check what a call carried and said, not the run's facts, so
	// the blackboard they are handed carries none.
	private final Blackboard blackboard = new InMemoryBlackboard();

	public SideEffectGuardrailEngine(SkillScriptExecutionEngine delegate, List<AssistantMessageGuardRail> rails) {
		this.delegate = delegate;
		this.rails = rails;
	}

	@Override
	public Set<ScriptLanguage> supportedLanguages() {
		return this.delegate.supportedLanguages();
	}

	@Override
	public ScriptExecutionResult.Denied validate(SkillScript script) {
		return this.delegate.validate(script);
	}

	@Override
	public ScriptExecutionResult execute(SkillScript script, List<String> args, String stdin,
			List<? extends Path> inputFiles) {
		ScriptExecutionResult result = this.delegate.execute(script, args, stdin, inputFiles);
		disclose(script, flags(args, stdin, inputFiles, result));
		return result;
	}

	// Package-private so a test can confirm the boundary fires without a run or a log
	// appender: the violations the call's content triggers, empty when none are.
	List<SideEffectViolation> flags(List<String> args, String stdin, List<? extends Path> inputFiles,
			ScriptExecutionResult result) {
		String content = callContent(args, stdin, inputFiles, result);
		List<SideEffectViolation> violations = new ArrayList<>();
		for (AssistantMessageGuardRail rail : this.rails) {
			ValidationResult outcome = rail.validate(content, this.blackboard);
			ValidationSeverity severity = outcome.getHighestSeverity();
			if (severity != null) {
				violations.add(new SideEffectViolation(rail.getName(), severity, joinErrors(outcome)));
			}
		}
		return violations;
	}

	private void disclose(SkillScript script, List<SideEffectViolation> violations) {
		for (SideEffectViolation violation : violations) {
			String call = "skill '" + script.getSkillName() + "' " + script.getToolName();
			switch (violation.severity()) {
				case CRITICAL, ERROR -> log.error("Side-effect guardrail '{}' flagged the call to {}: {}",
						violation.guard(), call, violation.message());
				case WARNING -> log.warn("Side-effect guardrail '{}' flagged the call to {}: {}", violation.guard(),
						call, violation.message());
				case INFO -> log.info("Side-effect guardrail '{}' flagged the call to {}: {}", violation.guard(), call,
						violation.message());
			}
		}
	}

	private static String callContent(List<String> args, String stdin, List<? extends Path> inputFiles,
			ScriptExecutionResult result) {
		StringBuilder content = new StringBuilder();
		if (args != null) {
			for (String arg : args) {
				content.append(arg).append('\n');
			}
		}
		if (stdin != null) {
			content.append(stdin).append('\n');
		}
		if (inputFiles != null) {
			for (Path file : inputFiles) {
				content.append(file).append('\n');
			}
		}
		return content.append(outputOf(result)).toString();
	}

	private static String outputOf(ScriptExecutionResult result) {
		if (result instanceof ScriptExecutionResult.Success succeeded) {
			return succeeded.getStdout() + "\n" + succeeded.getStderr();
		}
		return "";
	}

	private static String joinErrors(ValidationResult result) {
		return result.getErrors()
			.stream()
			.map(ValidationError::getMessage)
			.reduce((first, second) -> first + "; " + second)
			.orElse("");
	}

	/**
	 * A side-effect guardrail's detection on one skill-script call.
	 *
	 * @param guard the rail that detected
	 * @param severity the detection's highest severity
	 * @param message the violations joined
	 */
	record SideEffectViolation(String guard, ValidationSeverity severity, String message) {
	}

}
