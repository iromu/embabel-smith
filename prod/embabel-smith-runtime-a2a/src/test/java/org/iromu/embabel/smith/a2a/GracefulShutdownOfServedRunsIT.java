/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = EmbabelSmithA2aApplication.class,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1" })
class GracefulShutdownOfServedRunsIT {

	@Autowired
	private Environment environment;

	@Test
	@DisplayName("the boot is told to drain what it already accepted")
	void theServerIsToldToDrain() {
		assertThat(environment.getProperty("server.shutdown")).isEqualTo("graceful");
	}

	@Test
	@DisplayName("the drain is bounded by a number written down, not one inherited unseen")
	void theDrainIsBounded() {
		assertThat(environment.getProperty("spring.lifecycle.timeout-per-shutdown-phase")).isEqualTo("30s");
	}

}
