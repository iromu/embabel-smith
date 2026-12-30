/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.publish;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.SpecPaths;

/**
 * Publishes a {@link Publishable} as a subdirectory named after it under the destination
 * folder. A path that already exists there is a collision unless {@code --overwrite}
 * replaces it; replacement stages the new tree in a sibling directory and moves it into
 * place only once the writer has finished, so a writer that fails partway leaves the
 * previous artifact untouched instead of a partial directory.
 *
 * @author Ivan Rodriguez
 */
public class FolderPublisher implements Publisher {

	private final PublishTarget target;

	public FolderPublisher(PublishTarget target) {
		this.target = target;
	}

	@Override
	public PublishResult publish(Publishable unit, boolean overwrite, boolean push) throws IOException {
		Path unitDir = SpecPaths.resolveUnder(Path.of(this.target.location()), unit.name());
		Files.createDirectories(unitDir.getParent());
		checkCollision(unitDir, unit.name(), overwrite);
		// A plain createDirectory, not createTempDirectory: the published directory keeps
		// the destination's umask permissions instead of owner-only temp ones.
		Path staging = unitDir.getParent().resolve(unit.name() + ".publishing-" + UUID.randomUUID());
		Files.createDirectory(staging);
		try {
			unit.writeTo(staging);
		}
		catch (IOException | RuntimeException ex) {
			deleteQuietly(staging);
			throw ex;
		}
		// The old tree only moves aside once the new one is fully written, so a failed
		// writer never touches what is already published.
		Path backup = null;
		try {
			if (Files.exists(unitDir)) {
				backup = unitDir.getParent().resolve(unit.name() + ".replaced-" + UUID.randomUUID());
				Files.move(unitDir, backup);
			}
			Files.move(staging, unitDir);
		}
		catch (IOException | RuntimeException ex) {
			deleteQuietly(staging);
			restore(backup, unitDir, ex);
			throw ex;
		}
		if (backup != null) {
			// Best-effort: the new tree is already in place, and failing a durably
			// successful publish would be worse than a leftover backup directory.
			deleteQuietly(backup);
		}
		// The written directory is a real, lasting location: report it as it stands.
		return new PublishResult(unitDir.toString(), false);
	}

	private static void checkCollision(Path unitDir, String name, boolean overwrite) {
		if (Files.exists(unitDir) && !overwrite) {
			throw new CollisionException("A published artifact named '" + name + "' already exists at " + unitDir
					+ "; pass --overwrite to replace it");
		}
	}

	private static void restore(Path backup, Path unitDir, Exception original) {
		if (backup == null) {
			return;
		}
		try {
			Files.move(backup, unitDir);
		}
		catch (IOException | RuntimeException restoreFailure) {
			original.addSuppressed(restoreFailure);
		}
	}

	private static void deleteQuietly(Path dir) {
		if (!Files.exists(dir)) {
			return;
		}
		try (Stream<Path> stream = Files.walk(dir)) {
			stream.sorted(Comparator.reverseOrder()).forEach((path) -> {
				try {
					Files.delete(path);
				}
				catch (IOException ignored) {
					// Best-effort cleanup of a staging or backup sibling.
				}
			});
		}
		catch (IOException ignored) {
			// Best-effort cleanup of a staging or backup sibling.
		}
	}

}
