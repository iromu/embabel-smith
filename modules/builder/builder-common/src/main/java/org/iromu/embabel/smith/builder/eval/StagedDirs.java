/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

// The staged directory backs the deployed eval agent's lazily-read step repository, and
// eval agents are never undeployed: a staged directory lives as long as the process and
// is swept at its exit. One hook for every directory, so a host running the improvement
// loop does not accumulate one hook per cycle.
final class StagedDirs {

	private static final List<Path> STAGED = new CopyOnWriteArrayList<>();

	static {
		Runtime.getRuntime().addShutdownHook(new Thread(StagedDirs::sweep));
	}

	private StagedDirs() {
	}

	static void track(Path dir) {
		STAGED.add(dir);
	}

	static void sweep() {
		STAGED.forEach(StagedDirs::deleteTree);
	}

	// A leftover temp directory is a worse outcome than an aborted cleanup, so every
	// failure is ignored.
	static void deleteTree(Path dir) {
		if (!Files.exists(dir)) {
			return;
		}
		try (Stream<Path> walk = Files.walk(dir)) {
			walk.sorted(Comparator.reverseOrder()).forEach((path) -> {
				try {
					Files.delete(path);
				}
				catch (IOException ignored) {
					// best-effort cleanup of a staged directory
				}
			});
		}
		catch (IOException ignored) {
			// best-effort cleanup of a staged directory
		}
	}

}
