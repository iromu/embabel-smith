/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder;

import java.util.List;

import org.iromu.embabel.smith.builder.core.Recommendation;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.publish.PublishResult;
import org.iromu.embabel.smith.builder.security.ScanReport;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

public record BuildResult(Status status, String stage, String specName, Double score, List<String> issues,
		ScanReport scan, LifecycleMetadata lifecycle, PublishResult published, AgentSpec draft, AgentSpec builtSpec,
		MultiAgentSpec builtMultiAgentSpec, Recommendation recommendation, BuildFlow flow) {

	public enum Status {

		/** The build succeeded and the spec was published. */
		BUILT,

		/** The build stopped at a gate before publishing. */
		BLOCKED

	}

	public boolean isBuilt() {
		return this.status == Status.BUILT;
	}

	public static BuildResult built(String specName, double score, ScanReport scan, LifecycleMetadata lifecycle,
			PublishResult published) {
		return built(specName, score, scan, lifecycle, published, null);
	}

	public static BuildResult built(String specName, double score, ScanReport scan, LifecycleMetadata lifecycle,
			PublishResult published, Recommendation recommendation) {
		return new BuildResult(Status.BUILT, "done", specName, score, List.of(), scan, lifecycle, published, null, null,
				null, recommendation, null);
	}

	public static BuildResult blocked(String stage, String specName, List<String> issues, Double score, ScanReport scan,
			AgentSpec draft) {
		return new BuildResult(Status.BLOCKED, stage, specName, score,
				(issues != null) ? List.copyOf(issues) : List.of(), scan, null, null, draft, null, null, null, null);
	}

	/**
	 * A copy carrying the flow: {@code BuilderService} constructs the result before the
	 * flow is known.
	 */
	public BuildResult withFlow(BuildFlow flow) {
		return new BuildResult(this.status, this.stage, this.specName, this.score, this.issues, this.scan,
				this.lifecycle, this.published, this.draft, this.builtSpec, this.builtMultiAgentSpec,
				this.recommendation, flow);
	}

	/**
	 * A copy carrying the built unit: the agent spec a single-agent build stands behind.
	 * A dual build carries both units — the pair with {@link #withBuiltMultiAgentSpec} —
	 * and {@link #recommendation()} names which the build chose.
	 */
	public BuildResult withBuiltSpec(AgentSpec spec) {
		return new BuildResult(this.status, this.stage, this.specName, this.score, this.issues, this.scan,
				this.lifecycle, this.published, this.draft, spec, this.builtMultiAgentSpec, this.recommendation,
				this.flow);
	}

	/**
	 * A copy carrying the built unit: the multi-agent-spec a multi-agent build stands
	 * behind, present beside {@link #withBuiltSpec} when the build produced both
	 * candidates.
	 */
	public BuildResult withBuiltMultiAgentSpec(MultiAgentSpec multiAgentSpec) {
		return new BuildResult(this.status, this.stage, this.specName, this.score, this.issues, this.scan,
				this.lifecycle, this.published, this.draft, this.builtSpec, multiAgentSpec, this.recommendation,
				this.flow);
	}

	/** A human-readable build report for stdout. */
	public String report() {
		StringBuilder sb = new StringBuilder();
		if (isBuilt()) {
			sb.append("BUILD OK: ").append(this.specName).append('\n');
			appendFlow(sb);
			if (this.recommendation != null) {
				sb.append("  candidate:   ").append(this.recommendation.reason()).append('\n');
				Double multiAgentSpecScore = (null != this.recommendation.multiAgentSpec())
						? this.recommendation.multiAgentSpec().score() : null;
				sb.append("  candidates:  single ")
					.append(formatted(this.recommendation.single().score()))
					.append(", multi-agent specification ")
					.append(formatted(multiAgentSpecScore))
					.append('\n');
			}
			sb.append("  eval score:  ").append(String.format("%.3f", this.score)).append('\n');
			if (this.scan != null) {
				sb.append("  security:    ").append(this.scan.summary()).append('\n');
			}
			if (this.lifecycle != null) {
				sb.append("  lifecycle:   ")
					.append(this.lifecycle.state())
					.append(" (hash ")
					.append(shortHash(this.lifecycle.contentHash()))
					.append(", baseline ")
					.append(String.format("%.3f", this.lifecycle.baselinePassRate()))
					.append(")\n");
			}
			if (this.published != null) {
				sb.append("  published:   ").append(this.published.location());
				if (this.published.pushed()) {
					sb.append(" (pushed)");
				}
				sb.append('\n');
			}
		}
		else {
			sb.append("BUILD BLOCKED at ").append(this.stage).append(" (").append(this.specName).append(")\n");
			appendFlow(sb);
			if (this.score != null) {
				sb.append("  eval score:  ").append(String.format("%.3f", this.score)).append('\n');
			}
			for (String issue : this.issues) {
				sb.append("  - ").append(issue).append('\n');
			}
			if (this.draft != null) {
				sb.append("  draft:       ").append(this.draft.name()).append(" (retained for review)").append('\n');
			}
		}
		return sb.toString();
	}

	/**
	 * Absent when no driver stamped one: the report does not invent a flow it cannot
	 * name.
	 */
	private void appendFlow(StringBuilder sb) {
		if (this.flow != null) {
			sb.append("  flow:        ").append(this.flow.id()).append('\n');
		}
	}

	private static String shortHash(String hash) {
		return (hash == null || hash.length() <= 12) ? String.valueOf(hash) : hash.substring(0, 12);
	}

	private static String formatted(Double score) {
		return (null != score) ? String.format("%.3f", score) : "not scored";
	}
}
