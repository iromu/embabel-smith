/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.util.Map;

import org.iromu.embabel.smith.studio.rest.dto.CostSettingsRequest;
import org.iromu.embabel.smith.studio.rest.dto.CostSettingsResponse;
import org.iromu.embabel.smith.studio.storage.CostSettings;
import org.iromu.embabel.smith.studio.storage.CostSettingsService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// Model keys are stored verbatim: whether a model the catalog does not list makes sense is the user's business, not this endpoint's.
@RestController
public class CostSettingsController {

	private final CostSettingsService settingsService;

	public CostSettingsController(CostSettingsService settingsService) {
		this.settingsService = settingsService;
	}

	@GetMapping("/api/cost-settings")
	public CostSettings getSettings() {
		CostSettings loaded = this.settingsService.load();
		return (loaded != null) ? loaded : CostSettings.defaults();
	}

	@PutMapping("/api/cost-settings")
	public CostSettingsResponse setSettings(@RequestBody CostSettingsRequest request) {
		Map<String, Double> prices = (request.prices() != null) ? request.prices() : Map.of();
		String unusable = unusablePrice(prices);
		if (unusable != null) {
			return CostSettingsResponse.failed("Price for '" + unusable + "' must be a non-negative number.");
		}
		CostSettings settings = new CostSettings(prices);
		this.settingsService.save(settings);
		return CostSettingsResponse.of(settings);
	}

	private static String unusablePrice(Map<String, Double> prices) {
		for (var entry : prices.entrySet()) {
			Double price = entry.getValue();
			if (price == null || price < 0) {
				return entry.getKey();
			}
		}
		return null;
	}

}
