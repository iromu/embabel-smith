/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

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
 * The stand-in bean below stands for upstream's {@code mathToolGroup()}, which this
 * module's classpath cannot reach.
 *
 * @author Ivan Rodriguez
 */
class ForeignGroupAttributionIT {

	// Both annotations sit here: the assertions need the imported configuration and this
	// addon's own auto-configuration together.
	@SpringBootTest(properties = "spring.main.web-application-type=none")
	@org.junit.jupiter.api.Nested
	@DisplayName("a context holding one group of ours and one of theirs")
	@Import(ForeignGroupAttributionIT.SomebodyElsesGroups.class)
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

		// Not named mathToolGroup: a duplicate bean definition would take every boot in
		// this module down.
		@Bean
		ToolGroup foreignMathGroup() {
			return CodingToolGroups.ofTools("math", "Arithmetic, from upstream.", List.of());
		}

	}

}
