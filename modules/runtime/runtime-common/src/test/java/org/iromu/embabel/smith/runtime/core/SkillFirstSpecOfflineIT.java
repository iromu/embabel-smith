/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

// Offline: every run is expected to fail at its first model call; what is under test is where it fails.
@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
		"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
		// Fail fast on action failures (ActionQos defaults to 5 attempts with backoff).
		"embabel.agent.platform.action-qos.default.max-attempts=1",
		// A dead endpoint fails every invocation, so the 10-attempt data-binding ladder
		// is pure waiting.
		"embabel.agent.platform.llm-operations.data-binding.max-attempts=1" })
class SkillFirstSpecOfflineIT {

	/** The goal every leg attempts: the report at the end of the spec's progression. */
	private static final String GOAL = "taskReported";

	/** The definitions the goal depends on, each with the type only it produces. */
	private static final Map<String, String> PRODUCES = produces();

	/**
	 * The one definition the goal does not depend on, which is the control that keeps the
	 * pruned legs from passing on any failure whatsoever.
	 */
	private static final String NOT_A_PRODUCER = "escalate";

	@TempDir
	Path tmp;

	@Autowired
	private AgentPlatform platform;

	@Test
	void theChainStandsOnTypesBecauseEveryDefinitionItRemovesNamesWhatItUnproduced() throws IOException {
		Attempt whole = run(shipped(this.tmp.resolve("whole"), null), GOAL);

		assertThat(whole.outcome().error())
			.as("with every definition present the plan reaches the goal, so it fails at the model instead")
			.doesNotContain("unmet precondition");

		for (Map.Entry<String, String> producer : PRODUCES.entrySet()) {
			Attempt pruned = run(shipped(this.tmp.resolve("without-" + producer.getKey()), producer.getKey()), GOAL);

			assertThat(pruned.ingested().report().lines())
				.as("%s is the only producer of %s, so the source has to say it lost the definition", producer.getKey(),
						producer.getValue())
				.anyMatch(
						(line) -> line.startsWith("agent specification '" + producer.getKey() + "' failed validation"));
			assertThat(pruned.outcome().error()).as("and the goal that type feeds is unmet, not the run failed")
				.contains("unmet precondition")
				.contains(GOAL, "TaskReport");
		}

		Attempt control = run(shipped(this.tmp.resolve("without-" + NOT_A_PRODUCER), NOT_A_PRODUCER), GOAL);

		assertThat(control.ingested().report().lines()).as("the control's deletion is the same kind of deletion")
			.anyMatch((line) -> line.startsWith("agent specification '" + NOT_A_PRODUCER + "' failed validation"));
		assertThat(control.outcome().error())
			.as("but the goal does not run through that definition, so it stays reachable")
			.doesNotContain("unmet precondition");
	}

	@Test
	void aSourceCarryingNoSkillStillRunsItsDefinitions() throws IOException {
		Path bare = shipped(this.tmp.resolve("no-skill"), null);
		deleteSkills(bare);

		RuntimeCore core = core();
		IngestedSource ingested = core.ingest(SpecSource.parse("folder:" + bare).resolve());

		assertThat(ingested.report().lines()).as("the two definitions that asked for the skill are refused, by name")
			.allMatch((line) -> !line.contains("failed validation")
					|| (line.contains("workspace-inventory") && line.contains("not something the spec carries")));
		assertThat(ingested.report().lines())
			.anyMatch((line) -> line.startsWith("agent specification 'select' failed validation"));
		assertThat(ingested.report().lines())
			.anyMatch((line) -> line.startsWith("agent specification 'script' failed validation"));
		assertThat(ingested.goalNames()).as("the definitions that asked for nothing still deploy")
			.contains(GOAL, "runBriefEstablished", "intentionsPlanned", "workPerformed")
			.doesNotContain("skillChosen", "figuresFromScript");

		RunOutcome shallow = core.run(ingested, "runBriefEstablished", "list what is here", null, TrustTier.HIGH);
		assertThat(shallow.error())
			.as("a goal upstream of the missing skill is still plannable, so it fails at the model instead")
			.contains("runBriefEstablished")
			.doesNotContain("unmet precondition")
			.doesNotContain("workspace-inventory");

		RunOutcome deep = core.run(ingested, GOAL, "list what is here", null, TrustTier.HIGH);
		assertThat(deep.error())
			.as("and the goal downstream of it is the missing skill's doing, said as the goal's own unmet precondition")
			.contains("unmet precondition")
			.doesNotContain("workspace-inventory");
	}

	@Test
	void theSameSpecWithItsSkillResolvesTheSameTwoDeclarations(@TempDir Path control) throws IOException {
		IngestedSource ingested = core().ingest(SpecSource.parse("folder:" + shipped(control, null)).resolve());

		assertThat(ingested.report().lines()).as("the control: with the skill present both declarations resolve")
			.contains("select -> [shared-skills]", "script -> [shared-skills]");
		assertThat(ingested.report().lines()).as("and nothing was dropped on the way in")
			.noneMatch((line) -> line.contains("failed validation"));
	}

	private Attempt run(Path source, String goal) {
		RuntimeCore core = core();
		IngestedSource ingested = core.ingest(SpecSource.parse("folder:" + source).resolve());
		return new Attempt(ingested, core.run(ingested, goal, "carry the task through", null, TrustTier.HIGH));
	}

	private RuntimeCore core() {
		return new RuntimeCore(this.platform);
	}

	private Path shipped(Path into, String withoutStep) throws IOException {
		Path spec = agentSpecs().resolve("skill-first-agent");
		copyTree(spec, into);
		if (withoutStep != null) {
			Files.delete(into.resolve(withoutStep).resolve("steps").resolve(withoutStep + ".yml"));
		}
		return into;
	}

	private static void deleteSkills(Path source) throws IOException {
		try (Stream<Path> walk = Files.walk(source)) {
			List<Path> folders = walk.filter(Files::isDirectory)
				.filter((dir) -> dir.getFileName().toString().equals("skills"))
				.toList();
			for (Path folder : folders) {
				deleteTree(folder);
			}
		}
	}

	private static void deleteTree(Path root) throws IOException {
		try (Stream<Path> walk = Files.walk(root)) {
			for (Path path : walk.sorted((left, right) -> right.getNameCount() - left.getNameCount()).toList()) {
				Files.deleteIfExists(path);
			}
		}
	}

	private static void copyTree(Path from, Path to) throws IOException {
		try (Stream<Path> walk = Files.walk(from)) {
			for (Path path : walk.toList()) {
				Path destination = to.resolve(from.relativize(path).toString());
				if (Files.isDirectory(path)) {
					Files.createDirectories(destination);
				}
				else {
					Files.createDirectories(destination.getParent());
					Files.copy(path, destination);
				}
			}
		}
	}

	private static Path agentSpecs() {
		Path dir = Path.of("").toAbsolutePath();
		while (dir != null) {
			Path candidate = dir.resolve("agent-specs");
			if (Files.isDirectory(candidate)) {
				return candidate;
			}
			dir = dir.getParent();
		}
		throw new IllegalStateException("Could not locate the repository's agent-specs directory");
	}

	private static Map<String, String> produces() {
		Map<String, String> produced = new LinkedHashMap<>();
		produced.put("orient", "RunBrief");
		produced.put("select", "SkillDirective");
		produced.put("plan", "ActionPlan");
		produced.put("act", "WorkLog");
		produced.put("script", "ScriptEvidence");
		return Map.copyOf(produced);
	}

	private record Attempt(IngestedSource ingested, RunOutcome outcome) {
	}

}
