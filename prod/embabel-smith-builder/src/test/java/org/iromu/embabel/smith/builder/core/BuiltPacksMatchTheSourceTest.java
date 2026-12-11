/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.iromu.embabel.smith.builder.improve.BuilderPackSurface;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BuiltPacksMatchTheSourceTest {

	@Test
	void theBuiltPackFolderHoldsExactlyThePackSourceTree() throws IOException {
		Path built = BuilderPackPaths.root();
		Path source = BuilderPackSurface.root();

		assertThat(built.toAbsolutePath())
			.as("the classpath folder and the source folder are two places, so the comparison below has two sides")
			.isNotEqualTo(source.toAbsolutePath());

		Set<String> builtFiles = relativeNames(built);
		Set<String> sourceFiles = relativeNames(source);
		assertThat(sourceFiles).as("pack files under the source tree %s", source).isNotEmpty();
		assertThat(sourceFiles)
			.as("%s holds packs rather than a directory that happens to be named '%s'", source, BuilderPackPaths.ROOT)
			.filteredOn((name) -> name.endsWith("/manifest.yml"))
			.isNotEmpty();
		assertThat(builtFiles).as("pack files under the built folder %s", built).isNotEmpty();

		Set<String> onlyInBuild = new TreeSet<>(builtFiles);
		onlyInBuild.removeAll(sourceFiles);
		assertThat(onlyInBuild)
			.as("pack files the build output %s still holds and the source tree %s no longer has: a zombie the build"
					+ " never deletes (resources are copied, never pruned) that a dev-mode run and every pack-reading"
					+ " test goes on deploying", built, source)
			.isEmpty();

		Set<String> onlyInSource = new TreeSet<>(sourceFiles);
		onlyInSource.removeAll(builtFiles);
		assertThat(onlyInSource)
			.as("pack files the source tree %s has and the build output %s does not: this run would deploy a pack"
					+ " folder missing a step the loop can see and rewrite", source, built)
			.isEmpty();
	}

	private static Set<String> relativeNames(Path root) throws IOException {
		try (Stream<Path> walk = Files.walk(root)) {
			Set<String> names = new TreeSet<>();
			walk.filter(Files::isRegularFile)
				.forEach((file) -> names.add(root.relativize(file).toString().replace(File.separatorChar, '/')));
			return names;
		}
	}

}
