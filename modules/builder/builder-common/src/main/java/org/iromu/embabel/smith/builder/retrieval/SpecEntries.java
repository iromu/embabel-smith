/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.retrieval;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.iromu.embabel.smith.specformat.model.AgentSpec;

/**
 * Builds the index entry a spec contributes to retrieval. The matched text is the spec's
 * name, its goal description, every step description, then its external input type names
 * and its goal output type — carried verbatim in shape from the POC, because it is the
 * measured thing: type names alone made natural-language queries miss, since a task is
 * worded in meaning words rather than type names.
 *
 * @author Ivan Rodriguez
 */
public final class SpecEntries {

	private SpecEntries() {
	}

	/**
	 * The retrieval index entry for a spec. A spec with no descriptions still yields an
	 * entry, carrying its name and its type names.
	 * @param spec the spec to index.
	 * @return the index entry that retrieval scores the spec through.
	 */
	public static SpecEntry of(AgentSpec spec) {
		String name = spec.name();
		Set<String> externalInputs = externalInputTypes(spec);
		String outputType = spec.goalOutputType();
		StringBuilder text = new StringBuilder((name != null) ? name : "");
		if (spec.goal() != null && spec.goal().description() != null) {
			text.append(' ').append(spec.goal().description());
		}
		spec.steps().forEach((step) -> {
			if (step.description() != null) {
				text.append(' ').append(step.description());
			}
		});
		text.append(' ').append(String.join(" ", externalInputs));
		if (outputType != null) {
			text.append(' ').append(outputType);
		}
		return new SpecEntry(name, name, text.toString(), List.copyOf(externalInputs), outputType);
	}

	/**
	 * The types the spec consumes from outside itself: every step input type minus every
	 * type a step in the spec produces.
	 * @param spec the spec to read.
	 * @return the input types the spec needs from outside itself.
	 */
	private static Set<String> externalInputTypes(AgentSpec spec) {
		Set<String> produced = new LinkedHashSet<>();
		Set<String> inputs = new LinkedHashSet<>();
		spec.steps().forEach((step) -> {
			if (step.outputTypeName() != null) {
				produced.add(step.outputTypeName());
			}
			inputs.addAll(step.inputTypeNames());
		});
		inputs.removeAll(produced);
		return inputs;
	}

}
