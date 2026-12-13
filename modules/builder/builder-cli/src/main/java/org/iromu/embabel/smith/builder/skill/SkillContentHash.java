/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import org.iromu.embabel.smith.builder.lifecycle.ContentHash;

public final class SkillContentHash {

	private SkillContentHash() {
	}

	/**
	 * The deterministic hash of a skill's load-bearing surface. The scripts are taken in
	 * path order rather than generation order, so a redraft that shuffled them is not
	 * mistaken for a skill that changed.
	 * @param skill the generated skill.
	 * @param evals the suite it was validated against.
	 * @return the lowercase hex digest.
	 */
	public static String of(Skill skill, EvalSuite evals) {
		StringBuilder surface = new StringBuilder(skill.toSkillMd()).append("\n---\n").append(evals.toJson());
		skill.scriptSources()
			.forEach((path, source) -> surface.append("\n---\n").append(path).append('\n').append(source));
		return ContentHash.sha256Hex(surface.toString());
	}

}
