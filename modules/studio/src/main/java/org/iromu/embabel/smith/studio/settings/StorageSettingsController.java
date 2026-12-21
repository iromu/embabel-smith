/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.settings;

import org.iromu.embabel.smith.studio.storage.StorageContext;
import org.iromu.embabel.smith.studio.storage.StorageMigration;
import org.iromu.embabel.smith.studio.storage.StorageSettings;
import org.iromu.embabel.smith.studio.storage.StorageSettingsService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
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

	@GetMapping("/api/storage-status")
	public StorageStatusResponse getStatus() {
		return new StorageStatusResponse(this.storageContext.mode().wire(), this.storageContext.activeUrl(),
				this.storageContext.fallbackReason());
	}

	/**
	 * Copies every stored row into the target endpoint and rebinds to it, persisting the
	 * target as the configured endpoint. Serves the H2 fallback's hand-over and an
	 * external-to-external copy alike; the trace backend selection carries over.
	 * @param request the target endpoint.
	 * @return the per-table counts, or the refusal's reason.
	 */
	@PostMapping("/api/storage-migrate")
	public StorageMigrateResponse migrate(@RequestBody StorageMigrateRequest request) {
		String url = request.url();
		if ((url == null) || url.isBlank()) {
			return StorageMigrateResponse.failed("A target JDBC endpoint is required.");
		}
		try {
			StorageSettings persisted = this.settingsService.load();
			StorageSettings.TraceSettings trace = (persisted != null) ? persisted.trace()
					: StorageSettings.defaults().trace();
			StorageSettings next = new StorageSettings(
					new StorageSettings.DbSettings(url.trim(), request.user(), request.password()), trace);
			StorageMigration.MigrationCounts counts = this.storageContext.migrateTo(next);
			this.settingsService.save(next);
			return StorageMigrateResponse.of(counts);
		}
		catch (RuntimeException ex) {
			return StorageMigrateResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
	}

	private static StorageSettings toSettings(StorageSettingsRequest request) {
		boolean separate = StorageSettings.TRACE_POSTGRES_SEPARATE.equals(request.traceType());
		return new StorageSettings(new StorageSettings.DbSettings(request.url(), request.user(), request.password()),
				new StorageSettings.TraceSettings(request.traceType(), (separate) ? request.traceUrl() : null,
						(separate) ? request.traceUser() : null, (separate) ? request.tracePassword() : null));
	}

}
