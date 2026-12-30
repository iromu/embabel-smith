/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.alignment;

import org.iromu.embabel.smith.runtime.core.ScriptEngineConfig;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * The probe's boot: the platform's auto-configurations plus the script-engine config, so
 * the live run offers the skill's scripts through the engine the selection property
 * names.
 *
 * @author Ivan Rodriguez
 */
@SpringBootApplication
@Import(ScriptEngineConfig.class)
public class SkillAlignmentProbeApp {

	public static void main(String[] args) {
		SpringApplication.run(SkillAlignmentProbeApp.class, args);
	}

}
