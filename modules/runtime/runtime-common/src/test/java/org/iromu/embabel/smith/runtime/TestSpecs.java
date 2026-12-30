/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;

/**
 * Access to the test agent specs under {@code src/test/resources/test-specs}: builds
 * temporary folder-source libraries from named specs and resolves them.
 */
public final class TestSpecs {

	private TestSpecs() {
	}

	public static Path root() {
		try {
			return Path.of(Objects.requireNonNull(TestSpecs.class.getResource("/test-specs")).toURI());
		}
		catch (URISyntaxException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Copies the named specs into a fresh library directory and returns it. */
	public static Path library(Path target, String... specNames) throws IOException {
		Files.createDirectories(target);
		for (String spec : specNames) {
			copyRecursively(root().resolve(spec), target.resolve(spec));
		}
		return target;
	}

	public static ResolvedSpecSource resolve(Path libraryDir) {
		return SpecSource.parse("folder:" + libraryDir).resolve();
	}

	public static org.iromu.embabel.smith.specformat.model.AgentSpec read(String specName) throws IOException {
		return new org.iromu.embabel.smith.specformat.io.AgentSpecReader().read(root().resolve(specName));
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
