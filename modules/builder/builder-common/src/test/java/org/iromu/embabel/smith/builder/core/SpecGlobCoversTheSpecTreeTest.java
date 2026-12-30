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

import org.iromu.embabel.smith.builder.improve.BuilderAgentSpecSurface;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

class SpecGlobCoversTheSpecTreeTest {

	// The hints' spec globs are hand-written: scripts/native-hints.sh regenerates the
	// traced file wholesale and none of its runs drives a --flow spec, so nothing
	// automated would register a new spec file.
	private static final Path HINTS = Path.of("META-INF", "native-image", "org.iromu.embabel.smith",
			"builder-native-hints", "reachability-metadata.json");

	@Test
	void everySpecFileIsNamedByAResourceGlobInTheNativeHints() throws IOException {
		Path specs = BuilderAgentSpecSurface.root();
		Path resources = specs.getParent();
		// The hints ship in the module that builds the binary, builder-cli, which also
		// registers its own command classes — not beside the specs they register.
		Path hints = Path.of("..", "builder-cli", "src", "main", "resources").resolve(HINTS);
		assertThat(hints).as("the native hints that ship with the binary, in builder-cli").isRegularFile();

		List<PathMatcher> globs = specsGlobs(hints);
		assertThat(globs).as("resource globs registered for '%s/' in %s", BuilderAgentSpecPaths.ROOT, hints)
			.isNotEmpty();

		List<Path> files = specFiles(specs);
		assertThat(files).as("spec files under %s", specs).isNotEmpty();
		assertThat(files)
			.as("%s is a spec root rather than a directory that happens to be named '%s'", specs,
					BuilderAgentSpecPaths.ROOT)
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
			.as("spec files no glob in %s registers. A JVM run lists its classpath and never notices their absence"
					+ " from the image; the binary cannot resolve them by name, and the spec flow it is shipped to run"
					+ " is the first thing that finds out.", hints)
			.isEmpty();
	}

	private static List<PathMatcher> specsGlobs(Path hints) throws IOException {
		JsonNode resources = new ObjectMapper().readTree(hints.toFile()).path("resources");
		List<PathMatcher> matchers = new ArrayList<>();
		for (JsonNode entry : resources) {
			String glob = entry.path("glob").asText("");
			if (glob.startsWith(BuilderAgentSpecPaths.ROOT + "/")) {
				// A PathMatcher pattern is matched against this filesystem's separator,
				// and the hints are written with forward slashes. An identity on POSIX.
				String pattern = glob.replace('/', File.separatorChar);
				matchers.add(FileSystems.getDefault().getPathMatcher("glob:" + pattern));
			}
		}
		return matchers;
	}

	private static List<Path> specFiles(Path specs) throws IOException {
		try (Stream<Path> walk = Files.walk(specs)) {
			return walk.filter(Files::isRegularFile).sorted().toList();
		}
	}

}
