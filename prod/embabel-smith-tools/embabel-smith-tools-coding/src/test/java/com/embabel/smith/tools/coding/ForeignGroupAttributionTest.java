/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.tools.coding;

import java.util.List;

import com.embabel.agent.core.ToolGroup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The case the boot report exists for: a role that arrived with no switch of ours
 * anywhere in the deployment.
 *
 * <p>
 * The real instance is upstream's {@code ToolGroupsConfiguration.mathToolGroup()} bean,
 * present once {@code spring-ai-starter-mcp-client} is on the classpath. This addon
 * depends on no Embabel auto-configuration, so the bean below stands in for it. The real
 * bean's role is asserted by {@code ResolvedToolGroupsTest} in the runtime module.
 *
 * @author Ivan Rodriguez
 */
class ForeignGroupAttributionTest {

	/**
	 * The boot.
	 * <p>
	 * The annotations sit here rather than on the outer class: a {@code @Nested} class
	 * carrying both {@code @SpringBootTest} and {@code @Import} composes the imported
	 * configuration with this addon's own auto-configuration, and the assertions below
	 * need both halves.
	 */
	@SpringBootTest(properties = "spring.main.web-application-type=none")
	@org.junit.jupiter.api.Nested
	@DisplayName("a context holding one group of ours and one of theirs")
	@Import(ForeignGroupAttributionTest.SomebodyElsesGroups.class)
	class OneOfOursOneOfTheirs {

		@Autowired
		private ApplicationContext context;

		@Autowired
		private CodingToolsBootReport report;

		@Test
		@DisplayName("a group we did not register is in the registry, which is what makes the claim non-vacuous")
		void foreignGroupIsReallyThere() {
			assertThat(this.context.getBeansOfType(ToolGroup.class)).as("ours plus theirs").hasSize(2);
			assertThat(ToolCalls.roles(this.context.getBeansOfType(ToolGroup.class))).contains("math",
					CodingToolGroups.FILE_ROLE);
		}

		@Test
		@DisplayName("and the report says it is not ours, while still owning its own")
		void reportAttributesIt() {
			assertThat(this.report.notOurs()).containsExactly("math");
			assertThat(this.report.registeredByDefault()).containsExactly(CodingToolGroups.FILE_ROLE);
			assertThat(this.report.describe()).contains("not ours [math]");
		}

		@Test
		@DisplayName("presence without a switch is presence: no stray switch is invented for it")
		void presenceIsNotReportedAsASwitch() {
			assertThat(this.report.unknownSwitches()).isEmpty();
			assertThat(this.report.switchedOn()).isEmpty();
		}

	}

	/**
	 * A group authored by somebody else, standing in for the upstream configuration this
	 * module's classpath cannot reach.
	 */
	@Configuration(proxyBeanMethods = false)
	static class SomebodyElsesGroups {

		/**
		 * Named for what it is rather than borrowing upstream's {@code mathToolGroup}.
		 * The role it answers stays {@code math}. Any name outside this addon's own set
		 * exercises the membership rule just as well, and sharing upstream's name would
		 * risk a duplicate bean definition taking every boot in this module down.
		 * @return a group answering {@code math}
		 */
		@Bean
		ToolGroup foreignMathGroup() {
			return CodingToolGroups.ofTools("math", "Arithmetic, from upstream.", List.of());
		}

	}

}
