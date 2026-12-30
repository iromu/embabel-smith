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
		return mask((loaded != null) ? loaded : StorageSettings.defaults());
	}

	@PutMapping("/api/storage-settings")
	public StorageSettingsResponse setSettings(@RequestBody StorageSettingsRequest request) {
		StorageSettings settings = toSettings(request, this.settingsService.load());
		try {
			this.storageContext.bind(settings);
			this.settingsService.save(settings);
		}
		catch (RuntimeException ex) {
			return StorageSettingsResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
		return StorageSettingsResponse.of(mask(settings));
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

	private static StorageSettings toSettings(StorageSettingsRequest request, StorageSettings stored) {
		boolean separate = StorageSettings.TRACE_POSTGRES_SEPARATE.equals(request.traceType());
		String storedDbPassword = (stored != null) ? stored.specDb().password() : null;
		String storedTracePassword = (stored != null) ? stored.trace().password() : null;
		return new StorageSettings(
				new StorageSettings.DbSettings(request.url(), request.user(),
						unchanged(request.password(), storedDbPassword)),
				new StorageSettings.TraceSettings(request.traceType(), (separate) ? request.traceUrl() : null,
						(separate) ? request.traceUser() : null,
						(separate) ? unchanged(request.tracePassword(), storedTracePassword) : null));
	}

	/**
	 * A blank password means "unchanged" and the stored one is kept rather than wiped:
	 * the Storage pane's form never learns the real value, so it sends a blank box on
	 * every save that does not retype it. A blank request with nothing stored stays
	 * blank.
	 */
	private static String unchanged(String requested, String stored) {
		return (requested == null || requested.isBlank()) ? stored : requested;
	}

	/**
	 * The wire shape never carries a password: the on-disk document is chmod-0600
	 * precisely so the secret is not world-readable, and serving it over HTTP to anything
	 * that can reach the studio would undo that. The pane never reads it, so nulling it
	 * costs the UI nothing.
	 */
	private static StorageSettings mask(StorageSettings settings) {
		return new StorageSettings(
				new StorageSettings.DbSettings(settings.specDb().url(), settings.specDb().user(), null),
				new StorageSettings.TraceSettings(settings.trace().type(), settings.trace().url(),
						settings.trace().user(), null));
	}

}
