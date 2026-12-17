/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder;

import org.iromu.embabel.smith.builder.core.BuildTarget;
import org.iromu.embabel.smith.builder.core.GenerationTechnique;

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
