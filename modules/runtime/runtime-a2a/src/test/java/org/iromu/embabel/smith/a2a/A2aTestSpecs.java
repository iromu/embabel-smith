/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.stream.Stream;

final class A2aTestSpecs {

	static final String EXPLAIN = "explain";

	static final String EXTRACT = "extract";

	static final String SHELL = "shell";

	private A2aTestSpecs() {
	}

	static Path library(Path target, String... specNames) {
		try {
			Files.createDirectories(target);
			for (String spec : specNames) {
				copyRecursively(root().resolve(spec), target.resolve(spec));
			}
			return target;
		}
		catch (IOException ex) {
			throw new IllegalStateException("Cannot stage the A2A test library at " + target, ex);
		}
	}

	private static Path root() {
		try {
			return Path.of(Objects.requireNonNull(A2aTestSpecs.class.getResource("/a2a-test-specs")).toURI());
		}
		catch (URISyntaxException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static void copyRecursively(Path from, Path to) throws IOException {
		try (Stream<Path> walk = Files.walk(from)) {
			for (Path path : walk.toList()) {
				Path destination = to.resolve(from.relativize(path).toString());
				if (Files.isDirectory(path)) {
					Files.createDirectories(destination);
				}
				else {
					Files.copy(path, destination);
				}
			}
		}
	}

}
