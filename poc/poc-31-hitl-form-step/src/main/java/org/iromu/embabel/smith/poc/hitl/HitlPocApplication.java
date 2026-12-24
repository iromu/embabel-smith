/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.hitl;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Boots the agent platform so the HITL IT has a real runtime to park, checkpoint, lose
 * and restore. No model call is possible from this context: the goal plans on GOAP alone
 * and its action is hand-crafted, so the starter's endpoint properties only need to
 * satisfy auto-configuration.
 *
 * @author Ivan Rodriguez
 */
@SpringBootApplication
public class HitlPocApplication {

	public static void main(String[] args) {
		SpringApplication.run(HitlPocApplication.class, args);
	}

}
