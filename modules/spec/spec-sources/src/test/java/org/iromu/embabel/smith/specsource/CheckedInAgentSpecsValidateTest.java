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
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationIssue;
import org.iromu.embabel.smith.specformat.validation.ValidationResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An advisory fails the scan too — {@code isValid()} alone would not catch it.
 *
 * @author Ivan Rodriguez
 */
class CheckedInAgentSpecsValidateTest {

	/**
	 * The accepted advisories are properties of the writer, not of the pack; every other
	 * advisory fails here.
	 */
	private static final Set<String> ACCEPTED_ADVISORIES = Set.of("TOOL_GROUPS_FILE_NOT_PRESERVED_ON_REWRITE",
			"MCP_FILE_NOT_PRESERVED_ON_REWRITE");

	private final AgentSpecValidator validator = new AgentSpecValidator();

	@Test
	void everyCheckedInDefinitionValidates() {
		List<String> complaints = new ArrayList<>();
		List<String> accepted = new ArrayList<>();
		for (Path pack : checkedInDefinitions()) {
			String name = specName(pack);
			ValidationResult result = this.validator.validate(pack);
			accepted.addAll(acceptedNotes(name, result));
			String complaint = complaintFor(name, result);
			if (complaint != null) {
				complaints.add(complaint);
			}
		}
		// The accepted notes are written out rather than dropped, so a reader of the run
		// log sees which packs carry files the writer would lose, and why, whether or
		// not anything else in the run happens to fail.
		accepted.forEach((note) -> System.out.println("checked-in agent spec note: " + note));

		assertThat(complaints)
			.as(() -> "checked-in agent specs that do not validate; advisories this scan accepts:" + " " + accepted)
			.isEmpty();
	}

	@Test
	void theScanActuallyFindsTheKnownExamples() {
		// The guard against a vacuous pass above: if the locator found nothing, or found
		// only one directory, the loop would report success having checked nothing.
		List<String> names = checkedInDefinitions().stream().map(CheckedInAgentSpecsValidateTest::specName).toList();

		assertThat(names).contains("explainer", "reference-heavy", "arithmetic");
		assertThat(names).anyMatch((n) -> n.startsWith("coding-agent/"));
		assertThat(names).anyMatch((n) -> n.startsWith("skill-first-agent/"));
	}

	@Test
	void anAcceptedAdvisoryDoesNotFailTheScan(@TempDir Path dir) throws IOException {
		// Which side of the accepted list a pack falls on has to be said rather than
		// assumed: this is the fixture form of the green the scan reports for
		// auto-ontology.
		Path pack = minimalPack(dir);
		Files.writeString(pack.resolve("tool-groups.yml"), """
				includes:
				  file:
				    description: "The file tools"
				    tools:
				      - readFile
				""");

		ValidationResult result = this.validator.validate(pack);

		assertThat(result.advisories()).as(() -> result.issues().toString())
			.anyMatch((note) -> "TOOL_GROUPS_FILE_NOT_PRESERVED_ON_REWRITE".equals(note.code()));
		assertThat(complaintFor("fixture", result)).as(() -> "an accepted advisory must not fail the scan").isNull();
	}

	@Test
	void anAdvisoryTheScanHasNotAcceptedStillFails(@TempDir Path dir) throws IOException {
		// A key the upstream reader honors and the writer never emits is the cheapest
		// advisory to arrange. Since wave 1 the step-level llm and tools keys are
		// emitted,
		// so export is the one left.
		Path pack = minimalPack(dir);
		Path step = pack.resolve("steps/actOnIt.yml");
		Files.writeString(step, Files.readString(step) + "export: true\n");

		ValidationResult result = this.validator.validate(pack);

		assertThat(result.isValid()).as(() -> result.issues().toString()).isTrue();
		assertThat(result.advisories()).anyMatch((note) -> "KEY_NOT_PRESERVED_ON_REWRITE".equals(note.code()));
		assertThat(complaintFor("fixture", result)).as(() -> "an unaccepted advisory must still fail the scan")
			.isNotNull();
	}

	/** Why this pack is a problem, or null when the scan accepts it. */
	private static String complaintFor(String name, ValidationResult result) {
		List<ValidationIssue> blocking = new ArrayList<>(result.errors());
		blocking
			.addAll(result.advisories().stream().filter((note) -> !ACCEPTED_ADVISORIES.contains(note.code())).toList());
		if (blocking.isEmpty()) {
			return null;
		}
		StringBuilder report = new StringBuilder(name)
			.append(result.isValid() ? " (valid, with notes)" : " (NOT DEPLOYABLE)")
			.append('\n');
		for (ValidationIssue issue : result.issues()) {
			report.append("    ")
				.append(issue.severity())
				.append(' ')
				.append(issue.code())
				.append(" @ ")
				.append(issue.location())
				.append(" :: ")
				.append(issue.message())
				.append('\n');
		}
		return report.toString();
	}

	private static List<String> acceptedNotes(String name, ValidationResult result) {
		return result.advisories()
			.stream()
			.filter((note) -> ACCEPTED_ADVISORIES.contains(note.code()))
			.map((note) -> name + " :: " + note.code() + " @ " + note.location())
			.toList();
	}

	/** A deployable pack written out by hand, with no writer involved. */
	private static Path minimalPack(Path dir) throws IOException {
		Files.createDirectories(dir.resolve("steps"));
		Files.createDirectories(dir.resolve("types"));
		Files.writeString(dir.resolve("manifest.yml"), "name: fixture\nversion: 1.0.0\n");
		Files.writeString(dir.resolve("goal.yml"), "stepType: goal\nname: workDone\ndescription: \"The work is done\"\n"
				+ "outputTypeName: com.embabel.agent.spec.model.BackgroundMessage\nexport: true\n");
		Files.writeString(dir.resolve("steps/actOnIt.yml"), "stepType: action\nname: actOnIt\ndescription: \"Do the"
				+ " thing\"\ninputTypeNames:\n  - com.embabel.agent.domain.io.UserInput\noutputTypeName:"
				+ " com.embabel.agent.spec.model.BackgroundMessage\nprompt: |\n  Work on: {{userInput.content}}\n");
		return dir;
	}

	private static List<Path> checkedInDefinitions() {
		Path root = agentSpecsRoot();
		try (Stream<Path> walk = Files.walk(root, 3)) {
			return walk.filter(Files::isDirectory)
				.filter((d) -> Files.isRegularFile(d.resolve("manifest.yml")))
				.sorted(Comparator.comparing(Path::toString))
				.toList();
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not walk " + root, ex);
		}
	}

	/**
	 * Walks up from the module working directory; a fixed relative path would break under
	 * Maven.
	 */
	private static Path agentSpecsRoot() {
		for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
			Path candidate = dir.resolve("agent-specs");
			if (Files.isDirectory(candidate.resolve("explainer"))) {
				return candidate;
			}
		}
		throw new IllegalStateException("Could not locate the repository's agent-specs directory");
	}

	private static String specName(Path pack) {
		return agentSpecsRoot().relativize(pack).toString().replace('\\', '/');
	}

}
