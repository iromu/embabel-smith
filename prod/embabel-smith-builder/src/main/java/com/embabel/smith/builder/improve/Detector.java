/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder.improve;

import java.util.ArrayList;
import java.util.List;

import com.embabel.smith.builder.lifecycle.LifecycleMetadata;
import com.embabel.smith.builder.lifecycle.SpecContentHash;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.trace.TraceRecord;

/**
 * Decides whether a spec needs improvement, and why. It is a pure function of the spec's
 * trace window, its current pack content, and its lifecycle sidecar — no model calls, so
 * it is fully offline-testable.
 *
 * <p>
 * Three triggers: failed runs (not policy blocks), content drift (hash differs from
 * sidecar), and below baseline (injected re-eval hook scores lower). Policy blocks
 * (trust-tier, lifecycle) are excluded because refining prompts cannot fix them.
 *
 * @author Ivan Rodriguez
 */
public final class Detector {

	/** The prefix the runtime records for a trust-tier block. */
	public static final String TIER_BLOCK_PREFIX = "Run blocked by trust tier";

	/**
	 * The prefix the runtime records for a lifecycle block: the goal's pack was retired
	 * out of the library.
	 */
	public static final String LIFECYCLE_BLOCK_PREFIX = "Run blocked by lifecycle state";

	// Detects without a live re-eval (the below-baseline trigger is disabled).
	public Result detect(String spec, AgentSpec current, LifecycleMetadata sidecar, List<TraceRecord> window) {
		return detect(spec, current, sidecar, window, null);
	}

	// Detects using the supplied per-call re-eval hook (the "re-eval < baseline"
	// trigger); pass null to disable the below-baseline trigger for this call. The
	// failed-run and content-drift triggers are always evaluated.
	public Result detect(String spec, AgentSpec current, LifecycleMetadata sidecar, List<TraceRecord> window,
			ReevalHook hook) {
		List<String> reasons = new ArrayList<>();
		List<TraceRecord> failures = failedNonPolicyBlock(window);
		boolean regressed = false;
		if (!failures.isEmpty()) {
			reasons.add("failed runs");
		}
		if (hasDrift(current, sidecar)) {
			reasons.add("content drift");
		}
		if (hook != null && belowBaseline(hook.score(spec), sidecar.baselinePassRate())) {
			regressed = true;
			reasons.add("below baseline");
		}
		return new Result(!reasons.isEmpty(), regressed, List.copyOf(reasons), List.copyOf(failures));
	}

	// The failed runs in the window that are not policy blocks. A trust-tier block (the
	// granted tier does not allow the pack's tool groups) and a lifecycle block (the
	// goal's pack was retired) are both policy outcomes that refining prompts cannot fix,
	// so neither is refinement evidence.
	public static List<TraceRecord> failedNonPolicyBlock(List<TraceRecord> window) {
		List<TraceRecord> out = new ArrayList<>();
		for (TraceRecord record : window) {
			if (record.success()) {
				continue;
			}
			if (isTierBlock(record) || isLifecycleBlock(record)) {
				continue;
			}
			out.add(record);
		}
		return out;
	}

	// A failed run caused by the trust-tier gate (a policy block, not a spec defect).
	public static boolean isTierBlock(TraceRecord record) {
		return !record.success() && record.error() != null && record.error().startsWith(TIER_BLOCK_PREFIX);
	}

	// A failed run caused by the lifecycle gate — the goal's pack was retired out of the
	// library (a policy block, not a spec defect).
	public static boolean isLifecycleBlock(TraceRecord record) {
		return !record.success() && record.error() != null && record.error().startsWith(LIFECYCLE_BLOCK_PREFIX);
	}

	// Content drift: the current pack's content hash differs from the sidecar's recorded
	// hash.
	public static boolean hasDrift(AgentSpec current, LifecycleMetadata sidecar) {
		return !SpecContentHash.of(current).equals(sidecar.contentHash());
	}

	// A re-eval that does not reach the baseline (the "re-eval < baseline" trigger).
	public static boolean belowBaseline(double reevalScore, double baseline) {
		return reevalScore < baseline;
	}

	/** The "live re-eval < baseline" hook: returns the pack's current pass-rate. */
	@FunctionalInterface
	public interface ReevalHook {

		double score(String spec);

	}

	// The detection outcome: whether the spec is queued, whether it regressed, why, and
	// the failure traces to refine from.
	public record Result(boolean queued, boolean regressed, List<String> reasons, List<TraceRecord> failureTraces) {

		public static Result clean() {
			return new Result(false, false, List.of(), List.of());
		}
	}

}
