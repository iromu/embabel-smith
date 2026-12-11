/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

public enum GenerationTechnique {

	/** One model call emits the whole spec as JSON (the default). */
	SINGLE_SHOT("single-shot"),

	/** Embabel's NL compiler, which compiles the description into a draft. */
	EMBABEL("embabel");

	private final String id;

	GenerationTechnique(String id) {
		this.id = id;
	}

	/**
	 * The user-facing name of the technique, as accepted by {@code --technique} and the
	 * studio's generate request.
	 * @return the technique id.
	 */
	public String id() {
		return this.id;
	}

	public static GenerationTechnique parse(String value) {
		for (GenerationTechnique technique : values()) {
			if (technique.id.equalsIgnoreCase(value) || technique.name().equalsIgnoreCase(value)) {
				return technique;
			}
		}
		throw new IllegalArgumentException(
				"Unknown generation technique '" + value + "': expected " + SINGLE_SHOT.id + " or " + EMBABEL.id);
	}

	/**
	 * Parses a technique name leniently: anything unrecognized means the default.
	 * @param value the name to parse, possibly null or blank.
	 * @return the technique named, or {@link #SINGLE_SHOT} when unrecognized.
	 */
	public static GenerationTechnique from(String value) {
		try {
			return parse(value);
		}
		catch (IllegalArgumentException ex) {
			return SINGLE_SHOT;
		}
	}

}
