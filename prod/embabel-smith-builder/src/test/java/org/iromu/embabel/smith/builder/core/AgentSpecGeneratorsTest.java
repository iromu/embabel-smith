/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.Map;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.core.AgentPlatform;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class AgentSpecGeneratorsTest {

	@Test
	void productionMapHoldsEveryTechnique() {
		Map<GenerationTechnique, AgentSpecGenerator> generators = AgentSpecGenerators.production(mock(Ai.class),
				mock(AgentPlatform.class));

		assertThat(generators).hasSize(GenerationTechnique.values().length);
		assertThat(generators.keySet()).containsExactlyInAnyOrder(GenerationTechnique.values());
	}

	@Test
	void eachTechniqueReachesItsOwnGenerator() {
		Map<GenerationTechnique, AgentSpecGenerator> generators = AgentSpecGenerators.production(mock(Ai.class),
				mock(AgentPlatform.class));

		assertThat(generators.get(GenerationTechnique.SINGLE_SHOT)).isInstanceOf(SingleShotAgentSpecGenerator.class);
		assertThat(generators.get(GenerationTechnique.EMBABEL)).isInstanceOf(EmbabelAgentSpecGenerator.class);
	}

}
