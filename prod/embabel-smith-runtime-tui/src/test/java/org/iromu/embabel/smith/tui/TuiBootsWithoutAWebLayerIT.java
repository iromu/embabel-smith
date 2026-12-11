/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class TuiBootsWithoutAWebLayerIT {

	@Autowired
	private ApplicationContext context;

	@Test
	void theContextHoldsNoWebServer() {
		assertThat(this.context).isNotInstanceOf(WebApplicationContext.class);
	}

	@Test
	void theContextHoldsTheRunServiceAndTheSurface() {
		assertThat(this.context.getBean(AgentSpecRunService.class)).isNotNull();
		assertThat(this.context.getBean(TuiSurface.class)).isNotNull();
	}

}
