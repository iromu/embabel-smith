/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Persists the storage settings as a local JSON document (change:
 * smith-studio-postgres-storage).
 *
 * <p>
 * The settings configure the database, so they cannot live in it — they are written to
 * {@code
 *
<dir>
 * /storage.json} (default {@code ~/.embabel-smith/studio}), mode 0600 so the password is
 * not world-readable. The directory is overridable (a property in production, a temp dir
 * in tests). On a non-POSIX filesystem the permission is set best-effort and ignored.
 *
 * @author Ivan Rodriguez
 */
public class StorageSettingsService {

	private static final Logger log = LoggerFactory.getLogger(StorageSettingsService.class);

	private static final String FILE_NAME = "storage.json";

	private final Path file;

	private final ObjectMapper json = JsonMapper.builder()
		.changeDefaultPropertyInclusion((incl) -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	public StorageSettingsService(Path directory) {
		this.file = directory.resolve(FILE_NAME);
	}

	/**
	 * The directory the settings document and its siblings live in.
	 * @return the settings directory.
	 */
	Path directory() {
		return this.file.getParent();
	}

	/**
	 * The settings document, or {@code null} when no document exists yet.
	 * @return the settings document, or {@code null} when no document exists yet.
	 */
	public StorageSettings load() {
		if (!Files.isRegularFile(this.file)) {
			return null;
		}
		try {
			return this.json.readValue(Files.readString(this.file), StorageSettings.class);
		}
		catch (IOException ex) {
			throw new IllegalStateException(
					"Failed to read storage settings from " + this.file + ": " + ex.getMessage(), ex);
		}
	}

	/**
	 * Writes the settings document, creating the parent directory and setting mode 0600.
	 * Writes to a temp file with restricted permissions first, then atomically moves it
	 * into place so the document is never world-readable.
	 * @param settings the settings to persist.
	 */
	public void save(StorageSettings settings) {
		try {
			Files.createDirectories(this.file.getParent());
			Path tmp = Files.createTempFile(this.file.getParent(), "storage", ".tmp");
			try {
				setOwnerOnlyPermissions(tmp);
				Files.writeString(tmp, this.json.writeValueAsString(settings));
				Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			}
			catch (IOException | RuntimeException ex) {
				bestEffortDelete(tmp);
				throw ex;
			}
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Failed to save storage settings to " + this.file, ex);
		}
	}

	private void setOwnerOnlyPermissions(Path path) throws IOException {
		try {
			Set<PosixFilePermission> perms = EnumSet.of(PosixFilePermission.OWNER_READ,
					PosixFilePermission.OWNER_WRITE);
			Files.setPosixFilePermissions(path, perms);
		}
		catch (UnsupportedOperationException ex) {
			log.warn("Non-POSIX filesystem: cannot set owner-only permissions on {}", path);
		}
		catch (IOException ex) {
			log.warn("Failed to set owner-only permissions on {}; the settings document may be world-readable", path,
					ex);
		}
	}

	private static void bestEffortDelete(Path path) {
		try {
			Files.deleteIfExists(path);
		}
		catch (IOException ignored) {
			// Best-effort cleanup.
		}
	}

}
