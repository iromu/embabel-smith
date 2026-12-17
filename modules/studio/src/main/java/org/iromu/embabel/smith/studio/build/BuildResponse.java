/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.build;

import java.util.List;

import org.iromu.embabel.smith.builder.BuildResult;
import org.iromu.embabel.smith.builder.skill.SkillBuildResult;
import org.iromu.embabel.smith.studio.compose.LifecycleInfo;
import org.iromu.embabel.smith.studio.compose.PublishInfo;
import org.iromu.embabel.smith.studio.security.ScanInfo;

/**
 * One build's outcome, whichever target ran: {@code score} for an agent-spec build, the
 * lift and the two pass rates for a skill build. The skill's {@code skillName} arrives as
 * {@code packName} — to the caller both are the thing that was built.
 */
public record BuildResponse(String status, String stage, String packName, Double score, List<String> issues,
		ScanInfo scan, LifecycleInfo lifecycle, PublishInfo published, Double lift, Double withPassRate,
		Double withoutPassRate, String errorCode, String error) {

	public static BuildResponse of(BuildResult result) {
		return new BuildResponse(result.status().name(), result.stage(), result.packName(), result.score(),
				result.issues(), (result.scan() != null) ? ScanInfo.of(result.scan()) : null,
				(result.lifecycle() != null) ? LifecycleInfo.of(result.lifecycle()) : null,
				(result.published() != null) ? PublishInfo.of(result.published()) : null, null, null, null, null, null);
	}

	public static BuildResponse of(SkillBuildResult result) {
		return new BuildResponse(result.status().name(), result.stage(), result.skillName(), null, result.issues(),
				(result.scan() != null) ? ScanInfo.of(result.scan()) : null,
				(result.lifecycle() != null) ? LifecycleInfo.of(result.lifecycle()) : null,
				(result.published() != null) ? PublishInfo.of(result.published()) : null, result.lift(),
				result.withPassRate(), result.withoutPassRate(), null, null);
	}

	public static BuildResponse blocked(String stage, String packName, List<String> issues, String error) {
		return new BuildResponse("BLOCKED", stage, packName, null, issues, null, null, null, null, null, null, null,
				error);
	}

	/** The structured "no model endpoint" error. */
	public static BuildResponse noEndpoint(String message) {
		return new BuildResponse("BLOCKED", "config", null, null, List.of(), null, null, null, null, null, null,
				"MODEL_NOT_CONFIGURED", message);
	}
}
