/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder;

import com.embabel.smith.builder.core.BuildTarget;
import com.embabel.smith.builder.core.GenerationTechnique;

/**
 * The per-build knobs. A score gate of 1.0 means every eval task must pass.
 *
 * @param maxRefine the maximum number of refinement rounds to run.
 * @param scoreGate the minimum eval score required to pass the build gate.
 * @param overwrite whether to overwrite an existing published pack.
 * @param push whether to push the published pack to a remote.
 * @param technique the generation technique the build compiles with; {@code null} means
 * the {@link GenerationTechnique#SINGLE_SHOT} default.
 * @param target the artifact the build produces; {@code null} means the
 * {@link BuildTarget#AGENT_SPEC} default.
 * @param minLift the skill lift required to pass the skill build's gate; the with-skill
 * pass rate must exceed the no-skill baseline by more than this.
 * @param model the LLM the whole build runs on — generation, eval and refinement alike;
 * {@code null} or empty means each call uses the configured default.
 * @param maxInspect the maximum number of skill-inspection redrafts; the skill build
 * draws at most this many extra drafts before refusing the skill.
 * @param fullInspection whether the skill inspection also requests the checks that need
 * an external scanner, which an operator sets only on a machine where those tools are
 * installed.
 * @author Ivan Rodriguez
 */
public record BuildOptions(int maxRefine, double scoreGate, boolean overwrite, boolean push,
		GenerationTechnique technique, BuildTarget target, double minLift, String model, int maxInspect,
		boolean fullInspection) {

	/** Default value for {@link #maxRefine}: up to 3 refinement rounds. */
	public static final int DEFAULT_MAX_REFINE = 3;

	/** Default value for {@link #scoreGate}: a score gate of 1.0. */
	public static final double DEFAULT_SCORE_GATE = 1.0;

	/**
	 * Default value for {@link #minLift}: any lift that beats the baseline at all
	 * publishes.
	 */
	public static final double DEFAULT_MIN_LIFT = 0.0;

	/**
	 * Default value for {@link #maxInspect}: two redrafts, so at most three drafts and
	 * two extra model calls per skill build.
	 */
	public static final int DEFAULT_MAX_INSPECT = 2;

	public BuildOptions {
		technique = (technique != null) ? technique : GenerationTechnique.SINGLE_SHOT;
		target = (target != null) ? target : BuildTarget.AGENT_SPEC;
	}

	public BuildOptions(int maxRefine, double scoreGate, boolean overwrite, boolean push, GenerationTechnique technique,
			BuildTarget target, double minLift) {
		this(maxRefine, scoreGate, overwrite, push, technique, target, minLift, null);
	}

	/**
	 * The form for a caller that offers no request field for {@link #maxInspect()} or
	 * {@link #fullInspection()} (the studio), leaving both at their defaults.
	 */
	public BuildOptions(int maxRefine, double scoreGate, boolean overwrite, boolean push, GenerationTechnique technique,
			BuildTarget target, double minLift, String model) {
		this(maxRefine, scoreGate, overwrite, push, technique, target, minLift, model, DEFAULT_MAX_INSPECT, false);
	}

	public static BuildOptions defaults() {
		return new BuildOptions(DEFAULT_MAX_REFINE, DEFAULT_SCORE_GATE, false, false, GenerationTechnique.SINGLE_SHOT,
				BuildTarget.AGENT_SPEC, DEFAULT_MIN_LIFT);
	}
}
