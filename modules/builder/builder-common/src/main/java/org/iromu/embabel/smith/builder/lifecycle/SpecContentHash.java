/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.lifecycle;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;

/**
 * Deterministic content hash of an agent spec's load-bearing surface: the goal, each
 * action step, and each dynamic type. The step prompt is canonicalised last, as free
 * text, so nothing appended beside it can be mistaken for it.
 *
 * @author Ivan Rodriguez
 */
public final class SpecContentHash {

	private SpecContentHash() {
	}

	public static String of(AgentSpec pack) {
		StringBuilder canonical = new StringBuilder();
		canonical.append("goal:")
			.append(pack.goal().name())
			.append('|')
			.append(pack.goal().outputTypeName())
			.append('\n');
		for (ActionStepSpec step : pack.steps()) {
			canonical.append("step:")
				.append(step.name())
				.append("|in:")
				.append(step.inputTypeNames())
				.append("|out:")
				.append(step.outputTypeName())
				.append("|tools:")
				.append(step.toolGroups());
			// Ahead of the prompt, and only when there is a declaration to
			// write: a step with nothing to declare keeps the bytes — and so the
			// hash — its sidecar already records.
			List<ReferenceSpec> references = step.references();
			if (!references.isEmpty()) {
				canonical.append("|refs:").append(references);
			}
			canonical.append("|prompt:").append(step.prompt()).append('\n');
		}
		for (DynamicTypeDef type : pack.types()) {
			canonical.append("type:").append(type.name()).append("|props:").append(type.ownProperties()).append('\n');
		}
		return ContentHash.sha256Hex(canonical.toString());
	}

}
