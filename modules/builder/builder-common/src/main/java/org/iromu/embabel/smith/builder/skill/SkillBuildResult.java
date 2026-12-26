/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import java.util.List;
import java.util.stream.Collectors;

import org.iromu.embabel.smith.builder.BuildResult;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.publish.PublishResult;
import org.iromu.embabel.smith.builder.security.ScanReport;

public record SkillBuildResult(BuildResult.Status status, String stage, String skillName, Skill skill,
		Double withPassRate, Double withoutPassRate, Double lift, List<String> issues,
		List<Benchmark.EvalScore> perEval, ScanReport scan, LifecycleMetadata lifecycle, PublishResult published,
		InspectionReport inspection) {

	public SkillBuildResult {
		issues = (issues != null) ? List.copyOf(issues) : List.of();
		perEval = (perEval != null) ? List.copyOf(perEval) : List.of();
	}

	public boolean isBuilt() {
		return this.status == BuildResult.Status.BUILT;
	}

	public static SkillBuildResult built(String skillName, Skill skill, Benchmark.Summary summary, ScanReport scan,
			LifecycleMetadata lifecycle, PublishResult published, InspectionReport inspection) {
		return new SkillBuildResult(BuildResult.Status.BUILT, "done", skillName, skill, summary.withPassRate(),
				summary.withoutPassRate(), summary.lift(), List.of(), summary.perEval(), scan, lifecycle, published,
				inspection);
	}

	public static SkillBuildResult blocked(String stage, String skillName, List<String> issues,
			Benchmark.Summary summary, ScanReport scan) {
		return blocked(stage, skillName, issues, summary, scan, null);
	}

	public static SkillBuildResult blocked(String stage, String skillName, List<String> issues,
			Benchmark.Summary summary, ScanReport scan, InspectionReport inspection) {
		return new SkillBuildResult(BuildResult.Status.BLOCKED, stage, skillName, null,
				(summary != null) ? summary.withPassRate() : null, (summary != null) ? summary.withoutPassRate() : null,
				(summary != null) ? summary.lift() : null, issues, (summary != null) ? summary.perEval() : List.of(),
				scan, null, null, inspection);
	}

	/** A human-readable build report for stdout. */
	public String report() {
		StringBuilder sb = new StringBuilder();
		if (isBuilt()) {
			sb.append("SKILL BUILD OK: ").append(this.skillName).append('\n');
			appendLift(sb);
			sb.append("  scripts:     ").append(scriptSummary()).append('\n');
			if (this.scan != null) {
				sb.append("  security:    ").append(this.scan.summary()).append('\n');
			}
			appendInspection(sb);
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
			sb.append("SKILL BUILD BLOCKED at ").append(this.stage).append(" (").append(this.skillName).append(")\n");
			if (this.lift != null) {
				appendLift(sb);
			}
			for (String issue : this.issues) {
				sb.append("  - ").append(issue).append('\n');
			}
			for (Benchmark.EvalScore score : this.perEval) {
				sb.append("  eval ")
					.append(score.evalId())
					.append(" \"")
					.append(abbrev(score.prompt()))
					.append("\": with ")
					.append(score.withPassed())
					.append('/')
					.append(score.withTotal())
					.append(" vs without ")
					.append(score.withoutPassed())
					.append('/')
					.append(score.withoutTotal())
					.append('\n');
			}
			appendInspection(sb);
		}
		return sb.toString();
	}

	/**
	 * The inspection gate's own lines: what it ran, the score it gave, how many drafts it
	 * took, what it advised, and — always, whether or not anything came back incomplete —
	 * what it did not scan. A default build has to state plainly that it did no secret or
	 * code-risk scanning, because the absence of a complaint is not evidence that a scan
	 * ran.
	 * @param sb the report being built
	 */
	private void appendInspection(StringBuilder sb) {
		if (this.inspection == null) {
			return;
		}
		Double quality = this.inspection.qualityScore();
		int drafts = this.inspection.drafts();
		sb.append("  inspect:     ")
			.append(this.inspection.checksRun())
			.append(" checks run, quality ")
			.append((quality != null) ? String.format("%.1f/100", quality) : "not reported")
			.append(", ")
			.append(drafts)
			.append((drafts == 1) ? " draft" : " drafts")
			.append('\n');
		for (String scanner : this.inspection.incompleteScans()) {
			sb.append("  incomplete:  ").append(scanner).append(" did not complete its scan\n");
		}
		List<String> notRun = this.inspection.checksNotRun();
		sb.append("  not scanned: ").append(notRun.isEmpty() ? "none" : String.join(", ", notRun));
		if (!notRun.isEmpty()) {
			sb.append(" (no secret, security or code-risk scanning; pass --full-inspection to request them)");
		}
		sb.append('\n');
		List<String> advisories = this.inspection.advisoryFindings();
		if (!advisories.isEmpty()) {
			sb.append("  advisory:    ")
				.append(advisories.size())
				.append(" finding")
				.append((advisories.size() == 1) ? "" : "s")
				.append(", none blocking\n");
			for (String advisory : advisories) {
				sb.append("    - ").append(advisory).append('\n');
			}
		}
	}

	/**
	 * The pack's script count and paths, so a build answers plainly whether it carried
	 * scripts — an empty list is a legitimate answer for an all-judgement skill, and the
	 * report has to say so rather than leave the absence to be guessed at.
	 * @return the count with the script paths, or {@code none}
	 */
	private String scriptSummary() {
		List<SkillScript> scripts = (this.skill != null) ? this.skill.scripts() : List.of();
		if (scripts.isEmpty()) {
			return "none";
		}
		return scripts.size() + " (" + scripts.stream().map(SkillScript::path).collect(Collectors.joining(", ")) + ")";
	}

	private void appendLift(StringBuilder sb) {
		sb.append("  skill lift:  ")
			.append(String.format("%+.3f", this.lift))
			.append(" (with ")
			.append(String.format("%.3f", this.withPassRate))
			.append(" vs baseline ")
			.append(String.format("%.3f", this.withoutPassRate))
			.append(")\n");
	}

	private static String abbrev(String prompt) {
		if (prompt == null) {
			return "";
		}
		return (prompt.length() <= 60) ? prompt : prompt.substring(0, 60) + "...";
	}

	private static String shortHash(String hash) {
		return (hash == null || hash.length() <= 12) ? String.valueOf(hash) : hash.substring(0, 12);
	}

	public record InspectionReport(int checksRun, Double qualityScore, int drafts, List<String> advisoryFindings,
			List<String> incompleteScans, List<String> checksNotRun) {

		public InspectionReport {
			advisoryFindings = (advisoryFindings != null) ? List.copyOf(advisoryFindings) : List.of();
			incompleteScans = (incompleteScans != null) ? List.copyOf(incompleteScans) : List.of();
			checksNotRun = (checksNotRun != null) ? List.copyOf(checksNotRun) : List.of();
		}

	}

}
