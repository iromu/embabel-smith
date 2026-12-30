/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationIssue;

/**
 * The spec validation the store runs where a spec enters or leaves the studio: every
 * finding an agent spec carries, and for a multi-agent specification the cross-agent
 * findings on top of each member's own. An import door gates on these findings, and that
 * gate is errors-only: the model-form checks emit errors alone — the advisories live in
 * the directory-form checks of {@link AgentSpecValidator}, which the doors never call.
 *
 * @author Ivan Rodriguez
 */
final class SpecValidation {

	private static final AgentSpecValidator AGENT = new AgentSpecValidator();

	private static final MultiAgentSpecValidator MULTI_AGENT_SPEC = new MultiAgentSpecValidator();

	private SpecValidation() {
	}

	/**
	 * Every finding an agent spec carries, as messages.
	 * @param spec the spec to validate
	 * @return the findings, empty when the spec validates clean
	 */
	static List<String> issuesOf(AgentSpec spec) {
		return AGENT.validate(spec).issues().stream().map(ValidationIssue::message).toList();
	}

	/**
	 * Every finding a multi-agent specification carries: its cross-agent issues, then
	 * each member's own issues under the member's name.
	 * @param spec the multi-agent-spec to validate
	 * @return the findings, empty when the spec validates clean
	 */
	static List<String> issuesOf(MultiAgentSpec spec) {
		List<String> issues = new ArrayList<>(MULTI_AGENT_SPEC.validate(spec).issues());
		for (AgentSpec member : spec.agents()) {
			for (String issue : issuesOf(member)) {
				issues.add("agent '" + member.name() + "': " + issue);
			}
		}
		return issues;
	}

}
