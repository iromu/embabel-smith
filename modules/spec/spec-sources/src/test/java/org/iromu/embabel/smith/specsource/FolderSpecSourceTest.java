/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specsource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FolderSpecSourceTest {

	@TempDir
	Path root;

	private final AgentSpecWriter writer = new AgentSpecWriter();

	private Path writeExplainer(String dirName) throws IOException {
		return writer.write(SampleAgentSpecs.explainer(), root.resolve(dirName));
	}

	@Test
	void discoversThreeSpecsOneLevelDeep() throws IOException {
		writeExplainer("alpha");
		writer.write(SampleAgentSpecs.singleStep(), root.resolve("beta"));
		writeExplainer("gamma");
		// not a spec candidate (no manifest.yml) — silently ignored
		Files.createDirectories(root.resolve("notes"));
		Files.writeString(root.resolve("notes").resolve("README.md"), "not a spec");

		ResolvedSpecSource resolved = new FolderSpecSource("folder:" + root, root).resolve();

		assertThat(resolved.specs()).hasSize(3);
		assertThat(resolved.specs()).extracting(ResolvedSpec::name)
			.containsExactly("explainer", "trivial", "explainer");
		assertThat(resolved.specs()).extracting(ResolvedSpec::root)
			.containsExactlyInAnyOrder(root.resolve("alpha"), root.resolve("beta"), root.resolve("gamma"));
		assertThat(resolved.warnings()).isEmpty();
		assertThat(resolved.origin().uri()).isEqualTo("folder:" + root);
		assertThat(resolved.origin().root()).isEqualTo(root);
	}

	@Test
	void invalidSpecIsExcludedAndNamedInAWarning() throws IOException {
		writeExplainer("good");
		Path broken = writeExplainer("broken");
		Files.delete(broken.resolve("goal.yml"));

		ResolvedSpecSource resolved = new FolderSpecSource("folder:" + root, root).resolve();

		assertThat(resolved.specs()).hasSize(1);
		assertThat(resolved.specs().get(0).name()).isEqualTo("explainer");
		assertThat(resolved.warnings()).hasSize(1);
		assertThat(resolved.warnings().get(0)).contains("broken").contains("goal.yml");
	}

	@Test
	void emptyFolderResolvesToEmptySpecSetWithWarning() {
		ResolvedSpecSource resolved = new FolderSpecSource("folder:" + root, root).resolve();

		assertThat(resolved.specs()).isEmpty();
		assertThat(resolved.warnings()).hasSize(1);
		assertThat(resolved.warnings().get(0)).contains("no valid agent specs");
	}

	@Test
	void folderWithOnlyInvalidSpecsResolvesToEmptySpecSetWithWarnings() throws IOException {
		Path broken = writeExplainer("broken");
		Files.delete(broken.resolve("goal.yml"));

		ResolvedSpecSource resolved = new FolderSpecSource("folder:" + root, root).resolve();

		assertThat(resolved.specs()).isEmpty();
		assertThat(resolved.warnings()).hasSize(2);
	}

	@Test
	void theCheckedInCorpusIsDiscoveredOnlyOneLevelDeep() {
		Path specs = repositoryAgentSpecs();

		List<String> discovered = discoveredUnder(specs);

		assertThat(discovered).as("nothing a folder source finds is a definition the deeper scan misses")
			.isSubsetOf(deepDefinitions(specs));
		assertThat(discovered).as("the flat specs are found, so the claim above is not vacuous")
			.contains("arithmetic", "explainer");
		assertThat(discovered).as("a definition one level deeper is not scanned, whatever else is right about it")
			.doesNotContain("coding-agent/change", "skill-first-agent/plan");
	}

	/**
	 * A root that is itself a spec yields nothing: its own manifest.yml is never read.
	 */
	@Test
	void aSpecPointedAtRatherThanItsFolderResolvesToNothingWithoutAnError() {
		Path specs = repositoryAgentSpecs();
		Path spec = specs.resolve("arithmetic");

		ResolvedSpecSource resolved = new FolderSpecSource("folder:" + spec, spec).resolve();

		assertThat(resolved.specs()).as("a root that is itself a spec yields no candidate, so nothing deploys")
			.isEmpty();
		assertThat(resolved.warnings()).as("and the source says empty rather than throwing").hasSize(1);
		assertThat(resolved.warnings().get(0))
			.as("the empty-source warning, not a validation refusal — the"
					+ " distinction that shows the spec was never examined")
			.contains("no valid agent specs")
			.doesNotContain("failed validation");
		assertThat(discoveredUnder(specs))
			.as("the control: one level up the same spec is found, so the"
					+ " emptiness above is a fact about where the source looks")
			.contains("arithmetic");
	}

	@Test
	void missingRootFailsWithAnErrorNamingThePath() {
		Path missing = root.resolve("does-not-exist");

		assertThatThrownBy(() -> new FolderSpecSource("folder:" + missing, missing).resolve())
			.isInstanceOf(SpecSourceException.class)
			.hasMessageContaining(missing.toString());
	}

	private static List<String> discoveredUnder(Path root) {
		return new FolderSpecSource("folder:" + root, root).resolve()
			.specs()
			.stream()
			.map((spec) -> relativeTo(root, spec.root()))
			.toList();
	}

	private static List<String> deepDefinitions(Path root) {
		try (Stream<Path> walk = Files.walk(root, 3)) {
			return walk.filter(Files::isDirectory)
				.filter((dir) -> Files.isRegularFile(dir.resolve("manifest.yml")))
				.map((dir) -> relativeTo(root, dir))
				.sorted()
				.toList();
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot walk " + root, ex);
		}
	}

	private static Path repositoryAgentSpecs() {
		for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
			Path candidate = dir.resolve("agent-specs");
			if (Files.isDirectory(candidate.resolve("explainer"))) {
				return candidate;
			}
		}
		throw new IllegalStateException("Could not locate the repository's agent-specs directory");
	}

	private static String relativeTo(Path root, Path spec) {
		return root.relativize(spec).toString().replace('\\', '/');
	}

}
