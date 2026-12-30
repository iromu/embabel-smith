/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.List;
import java.util.Locale;

import com.embabel.agent.api.common.PlannerType;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlannerResolverTest {

	private final PlannerResolver resolver = new PlannerResolver();

	private static AgentSpec spec(String defaultPlanner) {
		return new AgentSpec(new AgentSpecManifest("spec", "1.0.0", defaultPlanner, null), null, List.of(), List.of());
	}

	@Test
	void defaultsToGoapWhenNothingIsConfigured() {
		assertThat(resolver.resolve(null, null)).isEqualTo(PlannerType.GOAP);
		assertThat(resolver.resolve(null, spec(null))).isEqualTo(PlannerType.GOAP);
	}

	@Test
	void honoursTheSpecManifestDefault() {
		assertThat(resolver.resolve(null, spec("GOAP"))).isEqualTo(PlannerType.GOAP);
	}

	@Test
	void runOverrideWinsOverTheSpecDefault() {
		assertThat(resolver.resolve("GOAP", spec(null))).isEqualTo(PlannerType.GOAP);
	}

	@Test
	void rejectsAnUnknownPlannerNamingTheSupportedOnes() {
		assertThatThrownBy(() -> resolver.resolve("NOPE", spec(null))).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("Unknown planner 'NOPE'")
			.hasMessageContaining("GOAP");
	}

	@Test
	void resolvesAValidPlannerUnderATurkishLocale() {
		// Under tr, toUpperCase() turns "hybrid" into "HYBRİD" (dotted İ), which
		// valueOf rejects; only Locale.ROOT keeps the name mappable.
		Locale previous = Locale.getDefault();
		Locale.setDefault(new Locale("tr", "TR"));
		try {
			assertThat(resolver.resolve("hybrid", spec(null))).isEqualTo(PlannerType.HYBRID);
			assertThat(resolver.resolve(null, spec("utility"))).isEqualTo(PlannerType.UTILITY);
		}
		finally {
			Locale.setDefault(previous);
		}
	}

}
