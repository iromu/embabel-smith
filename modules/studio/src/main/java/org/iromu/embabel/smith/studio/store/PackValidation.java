/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentsPack;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.AgentsPackValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationIssue;

/**
 * The spec validation the store runs where a pack enters or leaves the studio: every
 * finding an agent spec carries, and for an agents-pack the cross-agent findings on top
 * of each member's own. An import door gates on these findings, and that gate is
 * errors-only: the model-form checks emit errors alone — the advisories live in the
 * directory-form checks of {@link AgentSpecValidator}, which the doors never call.
 *
 * @author Ivan Rodriguez
 */
final class PackValidation {

	private static final AgentSpecValidator AGENT = new AgentSpecValidator();

	private static final AgentsPackValidator AGENTS_PACK = new AgentsPackValidator();

	private PackValidation() {
	}

	/**
	 * Every finding an agent spec carries, as messages.
	 * @param pack the spec to validate
	 * @return the findings, empty when the spec validates clean
	 */
	static List<String> issuesOf(AgentSpec pack) {
		return AGENT.validate(pack).issues().stream().map(ValidationIssue::message).toList();
	}

	/**
	 * Every finding an agents-pack carries: its cross-agent issues, then each member's
	 * own issues under the member's name.
	 * @param pack the agents-pack to validate
	 * @return the findings, empty when the pack validates clean
	 */
	static List<String> issuesOf(AgentsPack pack) {
		List<String> issues = new ArrayList<>(AGENTS_PACK.validate(pack).issues());
		for (AgentSpec member : pack.agents()) {
			for (String issue : issuesOf(member)) {
				issues.add("agent '" + member.name() + "': " + issue);
			}
		}
		return issues;
	}

}
