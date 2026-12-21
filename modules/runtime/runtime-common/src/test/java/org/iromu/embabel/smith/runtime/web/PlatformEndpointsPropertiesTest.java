/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.web;

import org.iromu.embabel.smith.runtime.web.PlatformEndpointsProperties.PlatformInfo;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformEndpointsPropertiesTest {

	private static final String SUMMARY = "/api/v1/platform-info";

	private static final String GOALS = SUMMARY + "/goals";

	private static final String AGENTS = SUMMARY + "/agents";

	private static final String TOOL_GROUPS = SUMMARY + "/tool-groups";

	private static final String PROCESS_STATUS = "/api/v1/process/run-1";

	private static final String PROCESS_EVENTS = "/events/process/run-1";

	@Nested
	class WithNoSwitchStated {

		@Test
		void everyPathTheLibraryServesIsAllowed() {
			var properties = new PlatformEndpointsProperties(null, null);

			assertThat(properties.allows(SUMMARY)).isTrue();
			assertThat(properties.allows(GOALS)).isTrue();
			assertThat(properties.allows(AGENTS)).isTrue();
			assertThat(properties.allows(TOOL_GROUPS)).isTrue();
			assertThat(properties.allows(PROCESS_STATUS)).isTrue();
			assertThat(properties.allows(PROCESS_EVENTS)).isTrue();
		}

	}

	@Nested
	class WithTheCollectiveSwitchOff {

		@Test
		void everyPathTheStarterServesIsRefused() {
			var properties = new PlatformEndpointsProperties(false,
					new PlatformInfo(true, true, true, true, true, true, true, true));

			assertThat(properties.allows(SUMMARY)).isFalse();
			assertThat(properties.allows(GOALS)).isFalse();
			assertThat(properties.allows(PROCESS_STATUS)).isFalse();
			assertThat(properties.allows(PROCESS_EVENTS)).isFalse();
		}

		@Test
		void theCollectiveSwitchRefusesEvenWhereTheFamilyWouldAllow() {
			var properties = new PlatformEndpointsProperties(false, null);

			assertThat(properties.allows(GOALS)).isFalse();
		}

	}

	@Nested
	class WithTheIntrospectionFamilySwitchedOff {

		@Test
		void everyIntrospectionPathIsRefused() {
			var properties = new PlatformEndpointsProperties(null,
					new PlatformInfo(false, null, null, null, null, null, null, null));

			assertThat(properties.allows(SUMMARY)).isFalse();
			assertThat(properties.allows(AGENTS)).isFalse();
			assertThat(properties.allows(GOALS)).isFalse();
			assertThat(properties.allows(TOOL_GROUPS)).isFalse();
		}

		@Test
		void theProcessTrioIsNotPartOfTheIntrospectionFamily() {
			var properties = new PlatformEndpointsProperties(null,
					new PlatformInfo(false, null, null, null, null, null, null, null));

			assertThat(properties.allows(PROCESS_STATUS)).isTrue();
			assertThat(properties.allows(PROCESS_EVENTS)).isTrue();
		}

	}

	@Nested
	class WithOneIntrospectionPathSwitchedOff {

		@Test
		void onlyThatPathIsRefused() {
			var properties = new PlatformEndpointsProperties(null,
					new PlatformInfo(null, null, null, false, null, null, null, null));

			assertThat(properties.allows(GOALS)).isFalse();
			assertThat(properties.allows(AGENTS)).isTrue();
			assertThat(properties.allows(SUMMARY)).isTrue();
			assertThat(properties.allows(PROCESS_STATUS)).isTrue();
		}

	}

	@Nested
	class WithASwitchOverridingTheFamilyDefault {

		@Test
		void aStatedPathValueOutranksTheFamilyDefaultInBothDirections() {
			var familyOff = new PlatformEndpointsProperties(null,
					new PlatformInfo(false, null, null, true, null, null, null, null));
			var familyOn = new PlatformEndpointsProperties(null,
					new PlatformInfo(true, null, null, false, null, null, null, null));

			assertThat(familyOff.allows(GOALS)).isTrue();
			assertThat(familyOff.allows(AGENTS)).isFalse();
			assertThat(familyOn.allows(GOALS)).isFalse();
			assertThat(familyOn.allows(AGENTS)).isTrue();
		}

	}

	@Nested
	class WithPathsTheGateDoesNotGovern {

		@Test
		void anythingOutsideTheStarterIsAlwaysAllowed() {
			var properties = new PlatformEndpointsProperties(false,
					new PlatformInfo(false, false, false, false, false, false, false, false));

			assertThat(properties.allows("/a2a")).isTrue();
			assertThat(properties.allows("/api/admin/runs")).isTrue();
			assertThat(properties.allows("/")).isTrue();
			assertThat(properties.allows(null)).isTrue();
		}

		@Test
		void aPathThatMerelySharesThePrefixIsNotGoverned() {
			var properties = new PlatformEndpointsProperties(false, null);

			assertThat(properties.allows(SUMMARY + "-something-else")).isTrue();
			assertThat(properties.allows("/api/v1/processes")).isTrue();
		}

	}

}
