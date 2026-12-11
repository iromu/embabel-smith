/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.composer;

import java.util.LinkedHashSet;
import java.util.Set;

import org.iromu.embabel.smith.common.model.AgentSpec;

/**
 * A node on the composition canvas: one spec (an exported goal + its action steps).
 *
 * @author Ivan Rodriguez
 */
public final class SpecNode {

	private final String id;

	private final AgentSpec pack;

	public SpecNode(AgentSpec pack) {
		this.pack = pack;
		this.id = pack.name();
	}

	public String id() {
		return this.id;
	}

	public AgentSpec pack() {
		return this.pack;
	}

	/**
	 * The output type of the spec's exported goal.
	 * @return the output type of the spec's exported goal.
	 */
	public String outputType() {
		return this.pack.goal().outputTypeName();
	}

	/**
	 * The types the spec consumes from outside itself: every action input type minus
	 * every type an action in the spec produces. Normally a single type (the spec's entry
	 * type).
	 * @return the external input types the spec consumes from outside itself.
	 */
	public Set<String> externalInputTypes() {
		Set<String> produced = new LinkedHashSet<>();
		Set<String> inputs = new LinkedHashSet<>();
		this.pack.steps().forEach((step) -> {
			if (step.outputTypeName() != null) {
				produced.add(step.outputTypeName());
			}
			inputs.addAll(step.inputTypeNames());
		});
		inputs.removeAll(produced);
		return inputs;
	}

	@Override
	public String toString() {
		return this.id + " (in: " + externalInputTypes() + " -> out: " + outputType() + ")";
	}

}
