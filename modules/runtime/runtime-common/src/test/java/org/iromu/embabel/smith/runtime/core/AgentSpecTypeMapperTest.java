/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.List;

import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.DynamicType;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecTypeMapperTest {

	private final AgentSpecTypeMapper mapper = new AgentSpecTypeMapper();

	private static AgentSpec packWithTypes() {
		DynamicTypeDef topicBrief = new DynamicTypeDef("TopicBrief", "The extracted topic",
				List.of(new PropertyDef("topic", "string", "What to explain")), List.of(), true);
		return new AgentSpec(null, null, List.of(), List.of(topicBrief));
	}

	@Test
	void mapsPackTypesToDynamicTypes() {
		DynamicType type = mapper.toDynamicTypes(packWithTypes()).get(0);

		assertThat(type.getName()).isEqualTo("TopicBrief");
		assertThat(type.getDescription()).isEqualTo("The extracted topic");
		assertThat(type.getOwnProperties()).extracting(com.embabel.agent.core.PropertyDefinition::getName)
			.containsExactly("topic");
	}

	@Test
	void allRuntimeTypesCombineBuiltinsAndPackTypes() {
		List<DomainType> types = mapper.allRuntimeTypes(packWithTypes());

		assertThat(types).extracting(DomainType::getName)
			.containsExactlyInAnyOrder("com.embabel.agent.domain.io.UserInput",
					"com.embabel.agent.spec.model.BackgroundMessage", "TopicBrief");
	}

}
