/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.testsupport.OfferingContract;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The differential half of the offering contract: the goals endpoint must offer exactly
// the canonical library's expected set, at both tiers, so the surface cannot drift into
// disagreeing with the other surfaces about what a run would accept. A fresh controller per
// tier: the controller caches a successful read, and one instance across tiers would never
// see the tier change.
class OfferingAgreementTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@TempDir
	Path library;

	@Test
	void theStandardTierOffersWhatTheContractExpects() throws Exception {
		OfferingContract.buildLibrary(library);

		assertThat(offered(controllerOver("folder:" + library, OfferingContract.STANDARD)))
			.isEqualTo(OfferingContract.offeredUnder(OfferingContract.STANDARD));
	}

	@Test
	void theHighTierOffersWhatTheContractExpects() throws Exception {
		OfferingContract.buildLibrary(library);

		assertThat(offered(controllerOver("folder:" + library, OfferingContract.HIGH)))
			.isEqualTo(OfferingContract.offeredUnder(OfferingContract.HIGH));
	}

	private static MockMvc controllerOver(String sourceUri, String tier) {
		return MockMvcBuilders
			.standaloneSetup(new A2uiController(null, new EmbabelSmithProperties(List.of(sourceUri), tier, null, null)))
			.build();
	}

	private static Set<String> offered(MockMvc mvc) throws Exception {
		var body = mvc.perform(get("/api/goals"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		var names = new HashSet<String>();
		MAPPER.readTree(body).forEach((node) -> names.add(node.asText()));
		return names;
	}

}
