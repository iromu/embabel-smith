/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specsource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import org.iromu.embabel.smith.specformat.io.Yaml;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every case reads files under {@code agent-specs/} — no model, no endpoint.
 *
 * @author Ivan Rodriguez
 */
class CheckedInBlockStepIsTerminalTest {

	private static final String SKILL_FIRST_PACK = "skill-first-agent";

	/**
	 * The type the block produces. Its spelling is the claim, so it is a literal here
	 * rather than a constant read from the definition it is asserted about.
	 */
	private static final String BLOCK_OUTPUT = "OpenQuestion";

	private static final Set<String> THE_TRIPLE = Set.of("question", "evidence", "continuation");

	@Test
	void theBlockNamesItsQuestionItsEvidenceAndItsContinuation() {
		var fields = ownPropertiesOf("escalate", BLOCK_OUTPUT);

		assertThat(fields).as("the outcome the escalate step produces carries all three, so a reader can act on it")
			.containsExactlyInAnyOrderElementsOf(THE_TRIPLE);
	}

	@Test
	void noStepInThatPackConsumesWhatTheBlockProduces() {
		List<String> consumers = stepsConsuming(BLOCK_OUTPUT);

		assertThat(consumers)
			.as("nothing takes the decision as an input, so no planner — GOAP or otherwise — can schedule a"
					+ " step past the block")
			.isEmpty();
		assertThat(goalOutputOf("escalate"))
			.as("and the block is a finished run's output rather than a half-run: it is what the definition"
					+ " exports")
			.isEqualTo(BLOCK_OUTPUT);
	}

	@Test
	void theSameReaderFindsAnInputWhereOneIsDeclared() {
		List<String> consumers = stepsConsuming("WorkLog");

		assertThat(consumers)
			.as("the case above denies a consumer by name, so the reading has to be shown able to find one"
					+ " where the pack declares it")
			.isNotEmpty();
	}

	private static Set<String> ownPropertiesOf(String definition, String typeName) {
		var node = read(skillFirstPack().resolve(definition).resolve("types").resolve(typeName + ".yml"));
		Set<String> names = new TreeSet<>();
		var ownProperties = node.path("ownProperties");
		for (var property : ownProperties) {
			names.add(property.path("name").asText());
		}
		return names;
	}

	private static String goalOutputOf(String definition) {
		return read(skillFirstPack().resolve(definition).resolve("goal.yml")).path("outputTypeName").asText();
	}

	private static List<String> stepsConsuming(String typeName) {
		List<String> found = new ArrayList<>();
		for (Path step : stepsOf(skillFirstPack())) {
			var inputs = read(step).path("inputTypeNames");
			for (var input : inputs) {
				if (typeName.equals(input.asText())) {
					found.add(step.getFileName().toString());
				}
			}
		}
		return found;
	}

	private static List<Path> stepsOf(Path pack) {
		try (Stream<Path> files = Files.walk(pack)) {
			return files.filter((file) -> file.getFileName().toString().endsWith(".yml")).filter((file) -> {
				Path parent = file.getParent();
				return parent != null && "steps".equals(String.valueOf(parent.getFileName()));
			}).toList();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * One YAML file as a tree.
	 * @param file the file to read
	 * @return its root node
	 */
	private static JsonNode read(Path file) {
		try {
			return Yaml.mapper().readTree(file.toFile());
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot read " + file, ex);
		}
	}

	private static Path skillFirstPack() {
		for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
			Path candidate = dir.resolve("agent-specs").resolve(SKILL_FIRST_PACK);
			if (Files.isDirectory(candidate)) {
				return candidate;
			}
		}
		throw new IllegalStateException("Could not locate the repository's agent-specs/" + SKILL_FIRST_PACK);
	}

}
