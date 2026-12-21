/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.testsupport.OfferingContract;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

// The differential half of the offering contract: the card's skill list must offer
// exactly the canonical library's expected set, at both tiers, so the surface cannot
// drift into disagreeing with the other surfaces about what a run would accept. A fresh
// reader per tier: the reader caches a successful read, and one instance across tiers
// would never see the tier change.
class OfferingAgreementTest {

	@TempDir
	Path library;

	@Test
	void theStandardTierOffersWhatTheContractExpects() {
		OfferingContract.buildLibrary(library);

		assertThat(offered("folder:" + library, OfferingContract.STANDARD))
			.isEqualTo(OfferingContract.offeredUnder(OfferingContract.STANDARD));
	}

	@Test
	void theHighTierOffersWhatTheContractExpects() {
		OfferingContract.buildLibrary(library);

		assertThat(offered("folder:" + library, OfferingContract.HIGH))
			.isEqualTo(OfferingContract.offeredUnder(OfferingContract.HIGH));
	}

	private static Set<String> offered(String sourceUri, String tier) {
		var skills = new A2uiSourceSkills(sourceUri, TrustTier.valueOf(tier.toUpperCase(Locale.ROOT))).skills();
		var names = new HashSet<String>();
		skills.forEach(skill -> names.add(skill.name()));
		return names;
	}

}
