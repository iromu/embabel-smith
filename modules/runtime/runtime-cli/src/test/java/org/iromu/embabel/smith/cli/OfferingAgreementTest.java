/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.cli;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.testsupport.OfferingContract;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

// The differential half of the offering contract: the shell's goal listing must offer
// exactly the canonical library's expected set, at both tiers, so the surface cannot drift
// into disagreeing with the other surfaces about what a run would accept.
class OfferingAgreementTest {

	@TempDir
	Path library;

	@Test
	void theStandardTierOffersWhatTheContractExpects() {
		OfferingContract.buildLibrary(library);

		var offered = new EmbabelSmithCliCommands(null, new EmbabelSmithProperties(List.of("folder:configured-source"),
				OfferingContract.STANDARD, null, null, null))
			.goals("folder:" + library);

		assertThat(Set.of(offered.split("\n"))).isEqualTo(OfferingContract.offeredUnder(OfferingContract.STANDARD));
	}

	@Test
	void theHighTierOffersWhatTheContractExpects() {
		OfferingContract.buildLibrary(library);

		var offered = new EmbabelSmithCliCommands(null, new EmbabelSmithProperties(List.of("folder:configured-source"),
				OfferingContract.HIGH, null, null, null))
			.goals("folder:" + library);

		assertThat(Set.of(offered.split("\n"))).isEqualTo(OfferingContract.offeredUnder(OfferingContract.HIGH));
	}

}
