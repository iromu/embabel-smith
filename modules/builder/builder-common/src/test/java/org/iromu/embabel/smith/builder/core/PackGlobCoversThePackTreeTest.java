/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.builder.improve.BuilderPackSurface;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PackGlobCoversThePackTreeTest {

	// The hints' pack globs are hand-written: scripts/native-hints.sh regenerates the
	// traced file wholesale and none of its runs drives a --flow pack, so nothing
	// automated would register a new pack file.
	private static final Path HINTS = Path.of("META-INF", "native-image", "org.iromu.embabel.smith",
			"builder-native-hints", "reachability-metadata.json");

	@Test
	void everyPackFileIsNamedByAResourceGlobInTheNativeHints() throws IOException {
		Path packs = BuilderPackSurface.root();
		Path resources = packs.getParent();
		// The hints ship in the module that builds the binary, builder-cli, which also
		// registers its own command classes — not beside the packs they register.
		Path hints = Path.of("..", "builder-cli", "src", "main", "resources").resolve(HINTS);
		assertThat(hints).as("the native hints that ship with the binary, in builder-cli").isRegularFile();

		List<PathMatcher> globs = specsGlobs(hints);
		assertThat(globs).as("resource globs registered for '%s/' in %s", BuilderPackPaths.ROOT, hints).isNotEmpty();

		List<Path> files = packFiles(packs);
		assertThat(files).as("pack files under %s", packs).isNotEmpty();
		assertThat(files)
			.as("%s is a pack root rather than a directory that happens to be named '%s'", packs, BuilderPackPaths.ROOT)
			.filteredOn((file) -> file.endsWith("manifest.yml"))
			.isNotEmpty();

		List<String> uncovered = new ArrayList<>();
		for (Path file : files) {
			Path relative = resources.relativize(file);
			if (globs.stream().noneMatch((glob) -> glob.matches(relative))) {
				uncovered.add(relative.toString().replace(File.separatorChar, '/'));
			}
		}
		assertThat(uncovered)
			.as("pack files no glob in %s registers. A JVM run lists its classpath and never notices their absence"
					+ " from the image; the binary cannot resolve them by name, and the pack flow it is shipped to run"
					+ " is the first thing that finds out.", hints)
			.isEmpty();
	}

	private static List<PathMatcher> specsGlobs(Path hints) throws IOException {
		JsonNode resources = new ObjectMapper().readTree(hints.toFile()).path("resources");
		List<PathMatcher> matchers = new ArrayList<>();
		for (JsonNode entry : resources) {
			String glob = entry.path("glob").asText("");
			if (glob.startsWith(BuilderPackPaths.ROOT + "/")) {
				// A PathMatcher pattern is matched against this filesystem's separator,
				// and the hints are written with forward slashes. An identity on POSIX.
				String pattern = glob.replace('/', File.separatorChar);
				matchers.add(FileSystems.getDefault().getPathMatcher("glob:" + pattern));
			}
		}
		return matchers;
	}

	private static List<Path> packFiles(Path packs) throws IOException {
		try (Stream<Path> walk = Files.walk(packs)) {
			return walk.filter(Files::isRegularFile).sorted().toList();
		}
	}

}
