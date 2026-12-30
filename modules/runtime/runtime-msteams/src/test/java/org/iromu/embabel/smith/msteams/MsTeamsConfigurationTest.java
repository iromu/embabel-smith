/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MsTeamsConfigurationTest {

	@Test
	void refusesAConnectorBootWithoutInboundAuth() {
		var settings = new MsTeamsSurfaceProperties("app-id", "app-secret", false, null, "connector", true,
				"the greeting");

		assertThatThrownBy(() -> new MsTeamsConfiguration().botConnectorClient(settings))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("auth-enabled");
	}

	@Test
	void buildsTheConnectorClientWhenAuthGuardsTheTrigger() {
		var settings = new MsTeamsSurfaceProperties("app-id", "app-secret", true, null, "connector", true,
				"the greeting");

		assertThat(new MsTeamsConfiguration().botConnectorClient(settings)).isNotNull();
	}

}
