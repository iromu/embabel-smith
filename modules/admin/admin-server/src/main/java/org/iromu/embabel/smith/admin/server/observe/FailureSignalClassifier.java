/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.observe;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import tools.jackson.databind.JsonNode;

/**
 * Classifies a run's failure signals: a failed step from the event stream, a refusal and
 * its kind from a listed entry's reason, an LLM retry or failure as a warning. A refusal
 * is never a failed step.
 *
 * @author Ivan Rodriguez
 */
public final class FailureSignalClassifier {

	private static final Pattern GRANTED_TIER = Pattern.compile("granted: ([a-z_]+)");

	private FailureSignalClassifier() {
	}

	// The listed entry's own verdict: a refusal classified by its reason, a failed run as
	// a run error. A running or finished entry carries no signal.
	public static Optional<RunSignal> fromRunEntry(RunEntry entry) {
		if (entry.status() == RunStatus.REFUSED) {
			return Optional.of(refusal(entry.refusalReason()));
		}
		if (entry.status() == RunStatus.FAILED) {
			return Optional.of(new RunSignal(SignalKind.RUN_ERROR, entry.refusalReason(), null));
		}
		return Optional.empty();
	}

	public static RunSignal refusal(String reason) {
		String text = ((reason != null) ? reason : "");
		if (text.contains("no tool group answers the role") || text.contains("registered nothing")) {
			return new RunSignal(SignalKind.UNREGISTERED_TOOL_GROUP, text, null);
		}
		if (text.contains("Run blocked by trust tier")) {
			Matcher matcher = GRANTED_TIER.matcher(text);
			String tier = matcher.find() ? matcher.group(1) : null;
			return new RunSignal(SignalKind.TIER_REFUSAL, text, tier);
		}
		return new RunSignal(SignalKind.RUN_ERROR, text, null);
	}

	// The event stream's own verdicts: a failed action result, the process's terminal
	// failure, and the LLM retries and failures as warnings.
	public static Optional<RunSignal> fromEvent(JsonNode event) {
		String type = event.path("type").asText("");
		return switch (type) {
			case "ActionExecutionResultEvent" -> failedStep(event);
			case "AgentProcessFailedEvent" -> Optional.of(new RunSignal(SignalKind.RUN_ERROR, type, null));
			case "LlmRetryEvent", "LlmFailureEvent", "LlmCallFailedEvent" ->
				Optional.of(new RunSignal(SignalKind.LLM_WARNING, type, null));
			default -> Optional.empty();
		};
	}

	private static Optional<RunSignal> failedStep(JsonNode event) {
		String status = event.path("actionStatus").path("status").asText("");
		if (!"FAILED".equals(status)) {
			return Optional.empty();
		}
		String action = event.path("action").path("name").asText("a step");
		return Optional.of(new RunSignal(SignalKind.FAILED_STEP, action, null));
	}

}
