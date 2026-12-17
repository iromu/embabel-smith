/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.registry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import tools.jackson.databind.json.JsonMapper;

/**
 * Persists the registry as a local JSON document at {@code registry.json} in its
 * directory, mode 0600, following the studio storage.json pattern.
 *
 * @author Ivan Rodriguez
 */
public class RegistryStore {

	private static final String FILE_NAME = "registry.json";

	private final Path file;

	private final JsonMapper json = JsonMapper.builder().build();

	public RegistryStore(Path directory) {
		this.file = directory.resolve(FILE_NAME);
	}

	public List<RuntimeEntry> load() {
		if (!Files.isRegularFile(this.file)) {
			return List.of();
		}
		try {
			RegistryDocument document = this.json.readValue(Files.readString(this.file), RegistryDocument.class);
			return (document != null && document.runtimes() != null) ? document.runtimes() : List.of();
		}
		catch (IOException | RuntimeException ex) {
			throw new IllegalStateException("Failed to read the registry from " + this.file + ": " + ex.getMessage(),
					ex);
		}
	}

	// A crash mid-write would leave a truncated document the store refuses to boot on,
	// so the write lands whole: temp file first, then an atomic move over the real one.
	public void save(List<RuntimeEntry> entries) {
		try {
			Files.createDirectories(this.file.getParent());
			Path temporary = this.file.resolveSibling(FILE_NAME + ".tmp");
			Files.writeString(temporary, this.json.writeValueAsString(new RegistryDocument(entries)));
			setOwnerOnlyPermissions(temporary);
			try {
				Files.move(temporary, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			}
			catch (AtomicMoveNotSupportedException ex) {
				Files.move(temporary, this.file, StandardCopyOption.REPLACE_EXISTING);
			}
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Failed to save the registry to " + this.file, ex);
		}
	}

	private void setOwnerOnlyPermissions(Path path) {
		try {
			Set<PosixFilePermission> perms = EnumSet.of(PosixFilePermission.OWNER_READ,
					PosixFilePermission.OWNER_WRITE);
			Files.setPosixFilePermissions(path, perms);
		}
		catch (UnsupportedOperationException ignored) {
			// Non-POSIX filesystem: the owner-only mode cannot be applied.
		}
		catch (IOException ignored) {
			// Best-effort: the document is still written.
		}
	}

	private record RegistryDocument(List<RuntimeEntry> runtimes) {
	}

}
