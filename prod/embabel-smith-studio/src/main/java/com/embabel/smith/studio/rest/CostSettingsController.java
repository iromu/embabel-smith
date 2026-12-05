/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.rest;

import java.util.Map;

import com.embabel.smith.studio.rest.dto.CostSettingsRequest;
import com.embabel.smith.studio.rest.dto.CostSettingsResponse;
import com.embabel.smith.studio.storage.CostSettings;
import com.embabel.smith.studio.storage.CostSettingsService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The cost settings surface: the price per model step call the Cost pane uses to price a
 * run. {@code GET} returns the current prices — an empty map before anything is
 * configured, never an error. {@code PUT} replaces the whole map and persists it,
 * refusing a price that is not a non-negative number without writing anything.
 *
 * <p>
 * Model keys are stored verbatim: pricing a model the endpoint's catalog does not list is
 * the user's business, not something this endpoint checks.
 *
 * @author Ivan Rodriguez
 */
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

	/**
	 * The first model whose price cannot price a run, or {@code null} when every price
	 * can.
	 * @param prices the proposed price table.
	 * @return the offending model name, or {@code null}.
	 */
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
