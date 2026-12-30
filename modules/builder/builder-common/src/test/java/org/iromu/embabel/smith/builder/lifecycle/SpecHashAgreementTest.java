/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.lifecycle;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.iromu.embabel.smith.builder.improve.BuilderAgentSpecSurface;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.iromu.embabel.smith.specsource.AgentSpecContentHasher;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

// Spec content identity has two implementations that can silently disagree: SpecContentHash
// hashes the loaded model the lifecycle sidecars record, AgentSpecContentHasher hashes the raw
// files an explicit allowlist names. Their values never match — the contract is agreement of
// equivalence classes: every edit one layer registers, the other registers too, and every
// file shape outside the allowlist is named here, never invisible.
class SpecHashAgreementTest {

	@TempDir
	Path temp;

	private final AgentSpecWriter writer = new AgentSpecWriter();

	private final AgentSpecReader reader = new AgentSpecReader();

	private Path fixtureSpec(String name) throws IOException {
		return this.writer.write(SampleAgentSpecs.explainer(), this.temp.resolve(name));
	}

	@Nested
	class TheStableHashers {

		@Test
		void theFileHasherReturnsTheSameValueAcrossRepeatedInvocations() throws IOException {
			Path spec = fixtureSpec("stable-files");

			String first = AgentSpecContentHasher.hash(spec);
			assertThat(AgentSpecContentHasher.hash(spec)).isEqualTo(first).isEqualTo(AgentSpecContentHasher.hash(spec));
		}

		@Test
		void theModelHasherReturnsTheSameValueAcrossRepeatedReads() throws IOException {
			Path spec = fixtureSpec("stable-model");

			String first = SpecContentHash.of(reader.read(spec));
			assertThat(SpecContentHash.of(reader.read(spec))).isEqualTo(first)
				.isEqualTo(SpecContentHash.of(reader.read(spec)));
		}

	}

	@Nested
	class TheEditAgreement {

		@Test
		void anEditedStepPromptMovesBothHashers() throws IOException {
			Path spec = fixtureSpec("edited-step");
			String fileHashBefore = AgentSpecContentHasher.hash(spec);
			String modelHashBefore = SpecContentHash.of(reader.read(spec));

			Path step = spec.resolve("steps").resolve("extractTopic.yml");
			String original = Files.readString(step);
			assertThat(original).as("the fixture prompt carries the sentence the edit replaces")
				.contains("From the user request below");
			Files.writeString(step, original.replace("From the user request below", "From the request below"));

			assertThat(AgentSpecContentHasher.hash(spec)).as("drift detection sees the edit")
				.isNotEqualTo(fileHashBefore);
			assertThat(SpecContentHash.of(reader.read(spec))).as("the lifecycle sidecar sees the edit too")
				.isNotEqualTo(modelHashBefore);
		}

		@Test
		void anEditedGoalMovesBothHashers() throws IOException {
			Path spec = fixtureSpec("edited-goal");
			String fileHashBefore = AgentSpecContentHasher.hash(spec);
			String modelHashBefore = SpecContentHash.of(reader.read(spec));

			Path goal = spec.resolve("goal.yml");
			String original = Files.readString(goal);
			assertThat(original).as("the fixture goal carries the name the edit replaces")
				.contains("explainerComplete");
			Files.writeString(goal, original.replace("explainerComplete", "explainerRenamed"));

			assertThat(AgentSpecContentHasher.hash(spec)).as("drift detection sees the edit")
				.isNotEqualTo(fileHashBefore);
			assertThat(SpecContentHash.of(reader.read(spec))).as("the lifecycle sidecar sees the edit too")
				.isNotEqualTo(modelHashBefore);
		}

	}

	@Nested
	class TheAllowlistCoverage {

		// Shapes outside the allowlist that may stay invisible, each with its reason. A
		// shape
		// matching no pattern here fails the coverage tests: the decision to hide a shape
		// belongs in the allowlist or in this set, never in silence.
		private static final Map<String, String> EXEMPTIONS = Map.ofEntries(
				Map.entry("**/types/.gitkeep", "git placeholder keeping an empty types directory in the tree"),
				Map.entry("**/skills/**",
						"skill content the agent loads at run time, never part of a hashed spec surface"),
				Map.entry("**/references/*.md",
						"material a spec's reference declarations point at; the declaration is hashed with its step, the referenced files are not"),
				Map.entry("**/README.md", "catalog and per-spec documentation READMEs, not spec content"),
				Map.entry("**/NOTES.md", "maintainer notes, not spec content"),
				Map.entry("*/agents.yml", "agents-list grouping metadata above the specs; itself not a spec"));

		@Test
		void everyShapeInTheBuilderSpecSourceIsCoveredByTheAllowlist() throws IOException {
			Path source = BuilderAgentSpecSurface.root();

			assertThat(relativeFiles(source)).as("the guard walked the builder's spec source tree").isNotEmpty();
			assertThat(uncoveredShapes(source)).as("every file shape under %s is inside the allowlist", source)
				.isEmpty();
		}

		@Test
		void everyShapeInTheAgentSpecsCatalogIsCoveredOrNamedExempt() throws IOException {
			Path catalog = Path.of("..", "..", "..", "agent-specs");
			assertThat(Files.isDirectory(catalog)).as("the catalog tree sits three levels above the module directory")
				.isTrue();

			assertThat(relativeFiles(catalog)).as("the guard walked the catalog tree").isNotEmpty();
			assertThat(uncoveredShapes(catalog))
				.as("every file shape under %s is inside the allowlist or named exempt above", catalog)
				.isEmpty();
		}

		@Test
		void anUnexpectedFileOutsideTheAllowlistFailsTheGuard() throws IOException {
			Path spec = fixtureSpec("unexpected-file");
			assertThat(uncoveredShapes(spec)).as("the fixture spec is clean before the probe").isEmpty();

			Files.writeString(spec.resolve("notes.md"), "a file the allowlist never learned about");

			assertThat(uncoveredShapes(spec)).as("the probe is the one shape the guard must name")
				.containsExactly("notes.md");
		}

		private Set<String> uncoveredShapes(Path treeRoot) throws IOException {
			Set<String> uncovered = new TreeSet<>();
			for (String relative : relativeFiles(treeRoot)) {
				if (!coveredByAllowlist(treeRoot, treeRoot.resolve(relative)) && exemptionFor(relative) == null) {
					uncovered.add(relative);
				}
			}
			return uncovered;
		}

		private static Set<String> relativeFiles(Path treeRoot) throws IOException {
			Set<String> names = new TreeSet<>();
			try (Stream<Path> walk = Files.walk(treeRoot)) {
				walk.filter(Files::isRegularFile).forEach(file -> names.add(slash(treeRoot.relativize(file))));
			}
			return names;
		}

		// Mirrors AgentSpecContentHasher.formatFiles exactly: the five root names, and
		// only
		// top-level yaml files below steps/ and types/.
		private static boolean coveredByAllowlist(Path treeRoot, Path file) {
			Path specRoot = specRootFor(treeRoot, file);
			if (specRoot == null) {
				return false;
			}
			String relative = slash(specRoot.relativize(file));
			if (List.of("manifest.yml", "goal.yml", "a2ui.yml", "tool-groups.yml", "mcp.json").contains(relative)) {
				return true;
			}
			int cut = relative.indexOf('/');
			return cut >= 0 && List.of("steps", "types").contains(relative.substring(0, cut))
					&& !relative.substring(cut + 1).contains("/")
					&& (relative.endsWith(".yml") || relative.endsWith(".yaml"));
		}

		private static Path specRootFor(Path treeRoot, Path file) {
			for (Path dir = file.getParent(); dir != null && dir.startsWith(treeRoot); dir = dir.getParent()) {
				if (Files.isRegularFile(dir.resolve("manifest.yml"))) {
					return dir;
				}
			}
			return null;
		}

		private static String exemptionFor(String relativePath) {
			for (Map.Entry<String, String> exemption : EXEMPTIONS.entrySet()) {
				if (matchesShape(exemption.getKey(), relativePath)) {
					return exemption.getValue();
				}
			}
			return null;
		}

		private static boolean matchesShape(String pattern, String path) {
			return matchesSegments(pattern.split("/"), 0, path.split("/"), 0);
		}

		private static boolean matchesSegments(String[] pattern, int patternIndex, String[] path, int pathIndex) {
			while (patternIndex < pattern.length) {
				if ("**".equals(pattern[patternIndex])) {
					for (int skip = pathIndex; skip <= path.length - (pattern.length - patternIndex - 1); skip++) {
						if (matchesSegments(pattern, patternIndex + 1, path, skip)) {
							return true;
						}
					}
					return false;
				}
				if (pathIndex >= path.length || !segmentMatches(pattern[patternIndex], path[pathIndex])) {
					return false;
				}
				patternIndex++;
				pathIndex++;
			}
			return pathIndex == path.length;
		}

		private static boolean segmentMatches(String patternSegment, String pathSegment) {
			if (!patternSegment.contains("*")) {
				return patternSegment.equals(pathSegment);
			}
			return pathSegment.matches(patternSegment.replace(".", "\\.").replace("*", ".*"));
		}

		private static String slash(Path relative) {
			return relative.toString().replace(File.separatorChar, '/');
		}

	}

}
