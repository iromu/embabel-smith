/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.Map;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.core.DataDictionary;

public final class AgentSpecGenerators {

	private AgentSpecGenerators() {
	}

	public static Map<GenerationTechnique, AgentSpecGenerator> production(Ai ai, DataDictionary dataDictionary) {
		return Map.of(GenerationTechnique.SINGLE_SHOT, new SingleShotAgentSpecGenerator(ai),
				GenerationTechnique.EMBABEL,
				new EmbabelAgentSpecGenerator(new DefaultAgentSpecCompiler(ai), dataDictionary));
	}

}
