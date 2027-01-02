/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;

@Component
public class StorageContext {

	private static final Logger log = LoggerFactory.getLogger(StorageContext.class);

	private final StorageSettingsService settingsService;

	private final JsonlTraceStore jsonlTraceStore;

	private final String propertyUrl;

	private final String propertyUser;

	private final String propertyPassword;

	private static final String FALLBACK_DB = "fallback";

	private static final String FALLBACK_USER = "sa";

	private static final String FALLBACK_PASSWORD = "";

	private final TraceStore traceStore = new DelegatingTraceStore();

	private volatile StorageBinding main;

	private volatile StorageBinding traceSeparate;

	private volatile TraceStore activeTrace;

	private volatile StorageMode mode = StorageMode.UNBOUND;

	private volatile String fallbackReason;

	public StorageContext(StorageSettingsService settingsService, JsonlTraceStore jsonlTraceStore, String propertyUrl,
			String propertyUser, String propertyPassword) {
		this.settingsService = settingsService;
		this.jsonlTraceStore = jsonlTraceStore;
		this.propertyUrl = propertyUrl;
		this.propertyUser = propertyUser;
		this.propertyPassword = propertyPassword;
		this.activeTrace = jsonlTraceStore;
	}

	@PostConstruct
	void startup() {
		StorageSettings settings = this.settingsService.load();
		if (settings == null) {
			settings = fromProperty();
		}
		if (settings != null && settings.specDb() != null && settings.specDb().isConfigured()) {
			try {
				bind(settings);
			}
			catch (RuntimeException ex) {
				log.warn("Storage database not reachable at startup; falling back to H2: {}", ex.getMessage());
				bindFallback(settings, ex);
			}
		}
	}

	// The fallback file lives beside the settings document and outlives the process, so
	// data written while the endpoint is down is still there to migrate after a restart.
	private void bindFallback(StorageSettings configured, RuntimeException cause) {
		StorageSettings fallback = new StorageSettings(
				new StorageSettings.DbSettings("jdbc:h2:" + this.settingsService.directory().resolve(FALLBACK_DB),
						FALLBACK_USER, FALLBACK_PASSWORD),
				configured.trace());
		try {
			bind(fallback);
			this.mode = StorageMode.FALLBACK_H2;
			this.fallbackReason = cause.getMessage();
		}
		catch (RuntimeException ex) {
			log.error("The H2 fallback database could not be bound either; starting unbound", ex);
		}
	}

	private StorageSettings fromProperty() {
		if (this.propertyUrl == null || this.propertyUrl.isBlank()) {
			return null;
		}
		return new StorageSettings(
				new StorageSettings.DbSettings(this.propertyUrl, this.propertyUser, this.propertyPassword),
				new StorageSettings.TraceSettings(StorageSettings.TRACE_JSONL, null, null, null));
	}

	/**
	 * The current specs/discovery binding, or {@code null} when unbound.
	 * @return the current binding, or {@code null} when unbound.
	 */
	public StorageBinding main() {
		return this.main;
	}

	/**
	 * True when a specs database is bound.
	 * @return true when a specs database is bound.
	 */
	public boolean isBound() {
		return this.main != null;
	}

	/**
	 * The specs/discovery binding, or a clear error when unbound.
	 * @return the specs/discovery binding.
	 */
	public StorageBinding requireMain() {
		StorageBinding b = this.main;
		if (b == null) {
			throw new StorageNotConfiguredException();
		}
		return b;
	}

	/**
	 * The stable trace store; delegates to the current backend.
	 * @return the stable trace store.
	 */
	public TraceStore traceStore() {
		return this.traceStore;
	}

	/**
	 * Rebinds storage: verifies the specs endpoint, atomically swaps the main binding
	 * (destroying the old one), and applies the trace backend. A separate trace database
	 * that is unreachable keeps the previous trace backend rather than failing this call.
	 * @param settings the settings to rebind storage to.
	 */
	public synchronized void bind(StorageSettings settings) {
		StorageBinding newMain = StorageBinding.create(settings.specDb());
		StorageBinding oldMain = this.main;
		this.main = newMain;
		this.mode = StorageMode.EXTERNAL;
		this.fallbackReason = null;
		if (oldMain != null) {
			oldMain.close();
		}
		applyTraceBackend(settings.trace());
	}

	/**
	 * Copies every stored row into the settings' endpoint and rebinds to it. The copy
	 * runs against a staged binding of the target, so a target that cannot be reached or
	 * filled leaves the current binding — and its mode — in place.
	 * @param next the settings to rebind to once the copy has succeeded.
	 * @return how many rows each table contributed.
	 */
	public synchronized StorageMigration.MigrationCounts migrateTo(StorageSettings next) {
		StorageBinding source = requireMain();
		StorageBinding staging = StorageBinding.create(next.specDb());
		StorageMigration.MigrationCounts counts;
		try {
			counts = StorageMigration.copy(source, staging);
		}
		catch (RuntimeException ex) {
			staging.close();
			throw ex;
		}
		staging.close();
		bind(next);
		return counts;
	}

	/**
	 * What the storage is bound to: the configured endpoint, the H2 fallback, or nothing.
	 * @return the current storage mode.
	 */
	public StorageMode mode() {
		return this.mode;
	}

	/**
	 * Why the configured endpoint was refused, when the fallback is what is bound.
	 * @return the startup failure's message, or {@code null} outside the fallback.
	 */
	public String fallbackReason() {
		return this.fallbackReason;
	}

	/**
	 * The bound endpoint's JDBC URL, or {@code null} when unbound.
	 * @return the bound JDBC URL.
	 */
	public String activeUrl() {
		StorageBinding b = this.main;
		return (b != null) ? b.url() : null;
	}

	private synchronized void applyTraceBackend(StorageSettings.TraceSettings trace) {
		String type = trace.typeOrDefault();
		switch (type) {
			case StorageSettings.TRACE_POSTGRES_SAME -> {
				this.activeTrace = (this.main != null) ? new JpaTraceStore(this::main) : this.jsonlTraceStore;
				closeSeparateIfUnused();
			}
			case StorageSettings.TRACE_POSTGRES_SEPARATE -> {
				try {
					StorageBinding newSeparate = StorageBinding
						.create(new StorageSettings.DbSettings(trace.url(), trace.user(), trace.password()));
					StorageBinding oldSeparate = this.traceSeparate;
					this.traceSeparate = newSeparate;
					if (oldSeparate != null) {
						oldSeparate.close();
					}
					this.activeTrace = new JpaTraceStore(() -> this.traceSeparate);
				}
				catch (RuntimeException ex) {
					log.warn("Separate trace database not reachable; keeping the current trace backend: {}",
							ex.getMessage());
				}
			}
			default -> {
				this.activeTrace = this.jsonlTraceStore;
				closeSeparateIfUnused();
			}
		}
	}

	private void closeSeparateIfUnused() {
		StorageBinding separate = this.traceSeparate;
		if (separate != null) {
			separate.close();
			this.traceSeparate = null;
		}
	}

	@PreDestroy
	public void shutdown() {
		StorageBinding m = this.main;
		if (m != null) {
			m.close();
		}
		StorageBinding t = this.traceSeparate;
		if (t != null) {
			t.close();
		}
	}

	/** Forwards to the current trace backend, which can be swapped at runtime. */
	private final class DelegatingTraceStore implements TraceStore {

		@Override
		public void append(TraceRecord record) {
			StorageContext.this.activeTrace.append(record);
		}

		@Override
		public ReadResult read() {
			return StorageContext.this.activeTrace.read();
		}

	}

}
