/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.trust;

import java.util.Arrays;
import java.util.Locale;

import org.iromu.embabel.smith.runtime.core.TrustTier;

/**
 * The trust tier a request names, parsed strictly: a request is never defaulted to a
 * tier, because the default is a policy decision the request never made — and the
 * permissive default would fail open.
 */
public final class TrustTiers {

	private TrustTiers() {
	}

	/**
	 * The tier the request names, or a refusal naming what it got wrong: a request is
	 * never defaulted, so both "none named" and "one the platform does not have" are
	 * errors rather than silent policies.
	 * @param tier the tier the request names
	 * @return the tier it names
	 * @throws IllegalArgumentException where the request names none or one the platform
	 * does not have, carrying the message the answering surface returns
	 */
	public static TrustTier parseStrict(String tier) {
		if (tier == null || tier.isBlank()) {
			throw new IllegalArgumentException("No trust tier named. Supported: " + supported());
		}
		try {
			return TrustTier.valueOf(tier.trim().toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("Unknown trust tier '" + tier.trim() + "'. Supported: " + supported(),
					ex);
		}
	}

	private static String supported() {
		return String.join(", ", Arrays.stream(TrustTier.values()).map(Enum::name).toList());
	}

}
