/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

/**
 * A saved spec's listing entry: agent specs and multi-agent-specs in one list, the counts
 * derived from the stored content so an entry never disagrees with the spec it names.
 *
 * @param name the spec name; the kind is {@link #SPEC} or {@link #MULTI_AGENT_SPEC}.
 * @param goal the goal name it aims at, or null when none is declared.
 * @param steps the step count; agents the agent count; skills the distinct skill count.
 * @param savedAt when the spec was saved (ISO-8601).
 * @author Ivan Rodriguez
 */
public record StoredSpecInfo(String name, String kind, String goal, int steps, int agents, int skills, String savedAt) {

	public static final String SPEC = "spec";

	public static final String MULTI_AGENT_SPEC = "multi-agent-spec";

}
