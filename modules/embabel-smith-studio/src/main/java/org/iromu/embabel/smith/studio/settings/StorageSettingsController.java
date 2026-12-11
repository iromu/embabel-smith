/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import org.iromu.embabel.smith.studio.rest.dto.StorageSettingsRequest;
import org.iromu.embabel.smith.studio.rest.dto.StorageSettingsResponse;
import org.iromu.embabel.smith.studio.storage.StorageContext;
import org.iromu.embabel.smith.studio.storage.StorageSettings;
import org.iromu.embabel.smith.studio.storage.StorageSettingsService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StorageSettingsController {

	private final StorageContext storageContext;

	private final StorageSettingsService settingsService;

	public StorageSettingsController(StorageContext storageContext, StorageSettingsService settingsService) {
		this.storageContext = storageContext;
		this.settingsService = settingsService;
	}

	@GetMapping("/api/storage-settings")
	public StorageSettings getSettings() {
		StorageSettings loaded = this.settingsService.load();
		return (loaded != null) ? loaded : StorageSettings.defaults();
	}

	@PutMapping("/api/storage-settings")
	public StorageSettingsResponse setSettings(@RequestBody StorageSettingsRequest request) {
		StorageSettings settings = toSettings(request);
		try {
			this.storageContext.bind(settings);
		}
		catch (RuntimeException ex) {
			return StorageSettingsResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
		this.settingsService.save(settings);
		return StorageSettingsResponse.of(settings);
	}

	private static StorageSettings toSettings(StorageSettingsRequest request) {
		boolean separate = StorageSettings.TRACE_POSTGRES_SEPARATE.equals(request.traceType());
		return new StorageSettings(new StorageSettings.DbSettings(request.url(), request.user(), request.password()),
				new StorageSettings.TraceSettings(request.traceType(), (separate) ? request.traceUrl() : null,
						(separate) ? request.traceUser() : null, (separate) ? request.tracePassword() : null));
	}

}
