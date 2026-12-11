/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.iromu.embabel.smith.studio.rest.dto.CostSettingsRequest;
import org.iromu.embabel.smith.studio.rest.dto.CostSettingsResponse;
import org.iromu.embabel.smith.studio.storage.CostSettings;
import org.iromu.embabel.smith.studio.storage.CostSettingsService;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the cost surface: the price table round-trips through its JSON
 * document, a PUT replaces it whole, and a price that cannot price a step is refused
 * without touching what is stored.
 */
class CostSettingsControllerTest {

	@TempDir
	Path settingsRoot;

	private CostSettingsController controller() {
		return new CostSettingsController(new CostSettingsService(settingsRoot));
	}

	private CostSettingsResponse put(Map<String, Double> proposed) {
		return controller().setSettings(new CostSettingsRequest(proposed));
	}

	private CostSettings get() {
		return controller().getSettings();
	}

	private static Map<String, Double> price(String model, double value) {
		var prices = new LinkedHashMap<String, Double>();
		prices.put(model, value);
		return prices;
	}

	@Nested
	class SavingPrices {

		@Test
		void returnsThePricesItWasGivenOnTheNextGet() {
			// The controller is rebuilt per call, so a price that comes back was read
			// from the document rather than kept in memory.
			assertThat(put(price("gpt-4o", 0.01)).ok()).isTrue();
			assertThat(get().prices()).containsExactly(Map.entry("gpt-4o", 0.01));
		}

		@Test
		void replacesTheWholeMapOnTheNextPut() {
			put(price("gpt-4o", 0.01));
			put(price("claude-sonnet", 0.03));
			assertThat(get().prices()).containsExactly(Map.entry("claude-sonnet", 0.03));
		}

		@Test
		void storesAModelTheEndpointCatalogDoesNotList() {
			put(price("a-model-nobody-has", 2.5));
			assertThat(get().prices()).containsExactly(Map.entry("a-model-nobody-has", 2.5));
		}

		@Test
		void readsAMissingPricesFieldAsAnEmptyTable() {
			put(price("gpt-4o", 0.01));
			assertThat(put(null).ok()).isTrue();
			assertThat(get().prices()).isEmpty();
		}

	}

	@Nested
	class BeforeAnythingIsConfigured {

		@Test
		void returnsAnEmptyPriceMapRatherThanAnError() {
			assertThat(get().prices()).isNotNull().isEmpty();
		}

	}

	@Nested
	class RefusingAPriceThatCannotPriceAStep {

		@Test
		void refusesANegativePriceWithoutStoringIt() {
			put(price("gpt-4o", 0.01));
			var proposed = new LinkedHashMap<String, Double>();
			proposed.put("gpt-4o", 0.01);
			proposed.put("bad-model", -0.5);

			CostSettingsResponse response = put(proposed);
			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("bad-model").contains("non-negative");
			assertThat(response.settings()).isNull();
			assertThat(get().prices()).containsExactly(Map.entry("gpt-4o", 0.01));
		}

		@Test
		void refusesAPriceThatIsNotThere() {
			var proposed = new HashMap<String, Double>();
			proposed.put("gpt-4o", null);

			CostSettingsResponse response = put(proposed);
			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("gpt-4o");
			assertThat(get().prices()).isEmpty();
		}

	}

}
