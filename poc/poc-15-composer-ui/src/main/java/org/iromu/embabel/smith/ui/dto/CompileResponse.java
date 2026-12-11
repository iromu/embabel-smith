/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.ui.dto;

import java.util.List;

import com.embabel.agent.spec.compile.AgentCompilationResult;
import com.embabel.agent.spec.model.PromptedActionSpec;
import org.iromu.embabel.smith.common.model.DraftQuality;

/**
 * The result of compiling a natural-language description into a draft.
 *
 * @author Ivan Rodriguez
 */
public record CompileResponse(String error, String goalName, String goalOutputType, boolean goalExport,
		List<ActionInfo> actions, String qualityVerdict, boolean degenerate, String qualityReason,
		List<String> issues) {

	public static CompileResponse noEndpoint(String error) {
		return new CompileResponse(error, null, null, false, List.of(), null, false, null, List.of());
	}

	public static CompileResponse badRequest(String error) {
		return new CompileResponse(error, null, null, false, List.of(), null, false, null, List.of());
	}

	public static CompileResponse from(AgentCompilationResult result) {
		String goalOutput = (result.getGoal() == null) ? null : result.getGoal().getOutputTypeName();
		List<String> actionOutputs = result.getActions().stream().map(PromptedActionSpec::getOutputTypeName).toList();
		DraftQuality.Assessment quality = DraftQuality.assess(goalOutput, actionOutputs);
		List<ActionInfo> actions = result.getActions()
			.stream()
			.map((a) -> new ActionInfo(a.getName(), List.copyOf(a.getInputTypeNames()), a.getOutputTypeName()))
			.toList();
		List<String> issues = result.getErrors()
			.stream()
			.map((e) -> e.getMessage() + " [" + e.getSource() + "]")
			.toList();
		return new CompileResponse(null, (result.getGoal() == null) ? null : result.getGoal().getName(), goalOutput,
				result.getGoal() != null && result.getGoal().getExport(), actions, quality.verdict().name(),
				quality.isDegenerate(), quality.reason(), issues);
	}
}
