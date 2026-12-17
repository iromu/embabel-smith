/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

public enum BuildTarget {

	/** An Embabel agent-spec pack (the default). */
	AGENT_SPEC("agent-spec"),

	/** An Agent Skill folder in the Agent Skills format. */
	SKILL("skill");

	private final String id;

	BuildTarget(String id) {
		this.id = id;
	}

	/**
	 * The user-facing name of the target, as accepted by {@code --target}.
	 * @return the target id.
	 */
	public String id() {
		return this.id;
	}

	public static BuildTarget parse(String value) {
		for (BuildTarget target : values()) {
			if (target.id.equalsIgnoreCase(value) || target.name().equalsIgnoreCase(value)) {
				return target;
			}
		}
		throw new IllegalArgumentException(
				"Unknown build target '" + value + "': expected " + AGENT_SPEC.id + " or " + SKILL.id);
	}

}
