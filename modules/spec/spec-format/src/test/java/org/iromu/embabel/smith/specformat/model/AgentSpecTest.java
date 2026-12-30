/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecTest {

	@Test
	void findsAStepByItsNameAndNullForAnUnknownOne() {
		AgentSpec spec = SampleAgentSpecs.explainer();

		assertThat(spec.step("extractTopic").name()).isEqualTo("extractTopic");
		assertThat(spec.step("writeExplainer").name()).isEqualTo("writeExplainer");
		assertThat(spec.step("noSuchStep")).isNull();
	}

}
