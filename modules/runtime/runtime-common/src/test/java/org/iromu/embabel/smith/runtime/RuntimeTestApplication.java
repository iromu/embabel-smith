/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime;

import org.iromu.embabel.smith.runtime.core.RePlanEventConfiguration;
import org.iromu.embabel.smith.runtime.core.ScriptEngineConfig;
import org.iromu.embabel.smith.runtime.core.ServedRunConfiguration;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Import;

/**
 * The boot the runtime's own tests bring the engine up through. The runtime is the engine
 * and ships no application class of its own — the served surfaces are sibling modules —
 * so these tests hang the platform's auto-configuration and the three engine
 * configurations on this test-scoped configuration instead. It wires nothing a served
 * surface does not also wire, minus the surface itself.
 *
 * @author Ivan Rodriguez
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@Import({ RePlanEventConfiguration.class, ScriptEngineConfig.class, ServedRunConfiguration.class })
public class RuntimeTestApplication {

}
