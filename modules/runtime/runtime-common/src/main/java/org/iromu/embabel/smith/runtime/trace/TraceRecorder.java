/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.trace;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.embabel.agent.core.ActionInvocation;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.spec.model.BackgroundMessage;
import org.iromu.embabel.smith.runtime.core.IngestedSource;
import org.iromu.embabel.smith.runtime.core.RunOutcome;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceStore;

// The blackboard binds step outputs under their decapitalized short name, which is the key the excerpts read.
public class TraceRecorder {

	/**
	 * Excerpts are truncated to this many characters (traces serve the improvement loop
	 * and the UI).
	 */
	public static final int DEFAULT_EXCERPT_LIMIT = 500;

	private final TraceStore store;

	private final int excerptLimit;

	public TraceRecorder(TraceStore store) {
		this(store, DEFAULT_EXCERPT_LIMIT);
	}

	public TraceRecorder(TraceStore store, int excerptLimit) {
		if (excerptLimit <= 0) {
			throw new IllegalArgumentException("the trace excerpt limit must be positive, got " + excerptLimit
					+ "; a zero limit would silently empty every excerpt the traces carry");
		}
		this.store = store;
		this.excerptLimit = excerptLimit;
	}

	public TraceRecord record(IngestedSource ingested, String goal, String input, TrustTier tier, RunOutcome outcome) {
		return record(ingested.source().origin().uri(), ingested.source(), ingested, goal, input, tier, outcome);
	}

	public TraceRecord record(String sourceUri, ResolvedSpecSource resolved, IngestedSource ingested, String goal,
			String input, TrustTier tier, RunOutcome outcome) {
		TraceRecord record = build(sourceUri, resolved, ingested, goal, input, tier, outcome);
		this.store.append(record);
		return record;
	}

	TraceRecord build(String sourceUri, ResolvedSpecSource resolved, IngestedSource ingested, String goal, String input,
			TrustTier tier, RunOutcome outcome) {
		String uri = (resolved != null) ? resolved.origin().uri() : sourceUri;
		String ref = null;
		String resolvedAt = null;
		if (resolved != null && uri.startsWith("git:")) {
			ref = pinnedRef(uri);
			resolvedAt = resolvedCommit(resolved.origin());
		}

		TraceRecord.SpecRef spec = null;
		if (ingested != null) {
			try {
				AgentSpec goalSpec = ingested.specForGoal(goal);
				ResolvedSpec resolvedSpec = ingested.source()
					.specs()
					.stream()
					.filter((candidate) -> candidate.name().equals(goalSpec.name()))
					.findFirst()
					.orElse(null);
				if (resolvedSpec != null) {
					spec = new TraceRecord.SpecRef(resolvedSpec.name(), resolvedSpec.contentHash());
				}
			}
			catch (RuntimeException ignored) {
				// goal not exported by any spec — the trace records the run without a
				// spec
			}
		}

		return new TraceRecord(UUID.randomUUID().toString(), Instant.now(),
				new TraceRecord.SourceRef(uri, ref, resolvedAt), spec, goal, input, outcome.plannerName(),
				tier.name().toLowerCase(Locale.ROOT), steps(ingested, outcome), outcome.success(), outcome.error(),
				outputExcerpt(outcome));
	}

	private List<TraceRecord.StepRecord> steps(IngestedSource ingested, RunOutcome outcome) {
		AgentProcess process = outcome.process();
		if (process == null) {
			return List.of();
		}
		Map<String, String> stepOutputTypes = new LinkedHashMap<>();
		if (ingested != null) {
			for (AgentSpec spec : ingested.specs()) {
				for (ActionStepSpec step : spec.steps()) {
					stepOutputTypes.putIfAbsent(step.name(), step.outputTypeName());
				}
			}
		}

		List<ActionInvocation> history = process.getHistory();
		boolean failed = process.getStatus() == AgentProcessStatusCode.FAILED;
		List<TraceRecord.StepRecord> records = new ArrayList<>();
		for (int i = 0; i < history.size(); i++) {
			ActionInvocation invocation = history.get(i);
			String status = (failed && i == history.size() - 1) ? "failed" : "completed";
			String excerpt = stepOutputExcerpt(process, stepOutputTypes.get(invocation.getActionName()));
			records.add(new TraceRecord.StepRecord(invocation.getActionName(), status,
					invocation.getRunningTime().toMillis(), excerpt));
		}
		return records;
	}

	private String stepOutputExcerpt(AgentProcess process, String outputTypeName) {
		if (outputTypeName == null) {
			return null;
		}
		Object value = process.getBlackboard().get(decapitalize(shortName(outputTypeName)));
		return (value != null) ? excerpt(String.valueOf(value)) : null;
	}

	private String outputExcerpt(RunOutcome outcome) {
		if (!outcome.success() || outcome.process() == null) {
			return null;
		}
		Object last = outcome.process().lastResult();
		String value = (last instanceof BackgroundMessage message) ? message.getContent() : String.valueOf(last);
		return excerpt(value);
	}

	/**
	 * The value truncated to the configured excerpt limit.
	 * @param value the value to excerpt
	 * @return the excerpted value
	 */
	private String excerpt(String value) {
		return truncate(value, this.excerptLimit);
	}

	static String truncate(String value, int limit) {
		if (value == null || value.length() <= limit) {
			return value;
		}
		return value.substring(0, limit);
	}

	/**
	 * The pinned ref of a {@code git:<url>[#<ref>]} URI, or {@code null} when unpinned.
	 * @param uri the git source URI
	 * @return the pinned ref, or {@code null} when unpinned
	 */
	private static String pinnedRef(String uri) {
		String rest = uri.substring("git:".length());
		int hash = rest.indexOf('#');
		return (hash < 0) ? null : rest.substring(hash + 1);
	}

	private static String resolvedCommit(ResolvedSpecSource.Origin origin) {
		try {
			Process process = new ProcessBuilder("git", "-C", origin.root().toString(), "rev-parse", "HEAD")
				.redirectErrorStream(true)
				.start();
			String out = new String(process.getInputStream().readAllBytes()).trim();
			if (process.waitFor() != 0 || out.isBlank()) {
				return null;
			}
			return out;
		}
		catch (Exception ex) {
			return null;
		}
	}

	private static String shortName(String typeName) {
		int idx = typeName.lastIndexOf('.');
		return (idx >= 0) ? typeName.substring(idx + 1) : typeName;
	}

	private static String decapitalize(String name) {
		return name.isEmpty() ? name : Character.toLowerCase(name.charAt(0)) + name.substring(1);
	}

}
