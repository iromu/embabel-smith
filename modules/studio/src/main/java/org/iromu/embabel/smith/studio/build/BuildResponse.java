/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.build;

import java.util.List;

import org.iromu.embabel.smith.builder.BuildResult;
import org.iromu.embabel.smith.builder.core.CandidateShape;
import org.iromu.embabel.smith.builder.skill.SkillBuildResult;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.studio.compose.LifecycleInfo;
import org.iromu.embabel.smith.studio.compose.PublishInfo;
import org.iromu.embabel.smith.studio.security.ScanInfo;

/**
 * One build's outcome, whichever target ran: {@code score} for an agent-spec build, the
 * lift and the two pass rates for a skill build. The skill's {@code skillName} arrives as
 * {@code specName} — to the caller both are the thing that was built. A built agent-spec
 * build carries both candidates it produced — {@code spec} and {@code multiAgentSpec},
 * each null when the build made only one — and {@code recommended} names which the build
 * chose, so the caller can offer the pick rather than only the recommendation.
 */
public record BuildResponse(String status, String stage, String specName, Double score, List<String> issues,
		ScanInfo scan, LifecycleInfo lifecycle, PublishInfo published, Double lift, Double withPassRate,
		Double withoutPassRate, AgentSpec spec, MultiAgentSpec multiAgentSpec, String recommended, BuiltSkill skill,
		String errorCode, String error) {

	public static BuildResponse of(BuildResult result) {
		return new BuildResponse(result.status().name(), result.stage(), result.specName(), result.score(),
				result.issues(), (result.scan() != null) ? ScanInfo.of(result.scan()) : null,
				(result.lifecycle() != null) ? LifecycleInfo.of(result.lifecycle()) : null,
				(result.published() != null) ? PublishInfo.of(result.published()) : null, null, null, null,
				result.builtSpec(), result.builtMultiAgentSpec(), recommended(result), null, null, null);
	}

	public static BuildResponse of(SkillBuildResult result) {
		return new BuildResponse(result.status().name(), result.stage(), result.skillName(), null, result.issues(),
				(result.scan() != null) ? ScanInfo.of(result.scan()) : null,
				(result.lifecycle() != null) ? LifecycleInfo.of(result.lifecycle()) : null,
				(result.published() != null) ? PublishInfo.of(result.published()) : null, result.lift(),
				result.withPassRate(), result.withoutPassRate(), null, null, null, skillOf(result), null, null);
	}

	public static BuildResponse blocked(String stage, String specName, List<String> issues, String error) {
		return new BuildResponse("BLOCKED", stage, specName, null, issues, null, null, null, null, null, null, null,
				null, null, null, null, error);
	}

	/** The structured "no model endpoint" error. */
	public static BuildResponse noEndpoint(String message) {
		return new BuildResponse("BLOCKED", "config", null, null, List.of(), null, null, null, null, null, null, null,
				null, null, null, "MODEL_NOT_CONFIGURED", message);
	}

	private static BuiltSkill skillOf(SkillBuildResult result) {
		if (result.skill() == null) {
			return null;
		}
		var skill = result.skill();
		return new BuiltSkill(skill.name(), skill.description(), skill.toSkillMd(),
				skill.scriptSources()
					.entrySet()
					.stream()
					.map((entry) -> new SkillScriptFile(entry.getKey(), entry.getValue()))
					.toList());
	}

	private static String recommended(BuildResult result) {
		if (result.recommendation() == null) {
			return null;
		}
		return (result.recommendation().shape() == CandidateShape.MULTI_AGENT) ? "multi-agent-spec" : "spec";
	}

	/**
	 * The built skill spec itself: the SKILL.md and every script beside it, so a skill
	 * build answers with the artifact it produced and not only its scores. Null on every
	 * outcome but a built skill build.
	 */
	public record BuiltSkill(String name, String description, String skillMd, List<SkillScriptFile> scripts) {

		public BuiltSkill {
			scripts = (scripts != null) ? List.copyOf(scripts) : List.of();
		}

	}

	/**
	 * One file of a built skill spec: its path within the spec folder and its content.
	 */
	public record SkillScriptFile(String path, String content) {
	}
}
