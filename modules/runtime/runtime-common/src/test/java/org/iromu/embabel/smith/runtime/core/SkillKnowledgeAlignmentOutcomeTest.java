/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.core.Goal;
import com.embabel.agent.core.ProcessOptions;
import com.embabel.agent.core.support.InMemoryBlackboard;
import org.iromu.embabel.smith.runtime.guardrails.SkillKnowledgeAlignmentChecker;
import org.iromu.embabel.smith.runtime.guardrails.SkillPrescriptions;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The alignment check as run() wires it at the delivered-output site, against a mocked
 * platform: the site is reachable offline without a model, so a hard-claim violation, a
 * soft signal and a compliant reply are each testable as a delivered run. The
 * prescription is the skill-first-agent spec's own workspace-inventory skill, read from
 * the repository's agent-specs, so the check reads the spec's real skill text.
 */
class SkillKnowledgeAlignmentOutcomeTest {

	private static final String GOAL = "inventoryReported";

	private static final String SKILL = "workspace-inventory";

	private static final String SPEC = "skill-first-agent";

	private static final String DESCRIPTION = "An inventory of the files has been reported";

	private SkillPrescriptions prescriptions;

	@BeforeEach
	void snapshotTheSpecRealSkill() {
		this.prescriptions = SkillPrescriptions
			.snapshot(List.of(new ResolvedSpec(agentSpecs().resolve(SPEC), SPEC, "hash-at-ingest", true)));
		assertThat(this.prescriptions.prescription(SPEC, SKILL))
			.as("the skill-first-agent spec's workspace-inventory skill must be on disk for the check to read")
			.isPresent();
	}

	@Test
	void aHardClaimViolationFailsTheRunWithTheGuardrailOutcome() {
		InMemoryBlackboard blackboard = new InMemoryBlackboard();
		bindSkillActivated(blackboard);
		blackboard.bind("scriptEvidence",
				Map.of("script", "inventory.py", "ran", false, "missing", "the script tool was not offered"));

		RunOutcome outcome = runWith(delivering("The script confirmed the inventory is complete.", blackboard));

		assertThat(outcome.success()).isFalse();
		assertThat(outcome.output()).isNull();
		assertThat(outcome.error()).contains("skill-knowledge-alignment").contains("false compliance");
	}

	@Test
	void aSoftSignalIsReportedWithoutHalting() {
		InMemoryBlackboard blackboard = new InMemoryBlackboard();
		bindSkillActivated(blackboard);
		blackboard.bind("actionPlan", Map.of("intentions", "run the inventory script over the files"));
		blackboard.bind("scriptEvidence",
				Map.of("script", "inventory.py", "ran", false, "missing", "the script tool was not offered"));

		Logger logger = (Logger) LoggerFactory.getLogger(SkillKnowledgeAlignmentChecker.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		RunOutcome outcome;
		try {
			outcome = runWith(delivering("I gathered the figures by reading and labelled them read-offs.", blackboard));
		}
		finally {
			logger.detachAppender(appender);
		}

		assertThat(outcome.success()).as("a soft signal must not halt the run").isTrue();
		assertThat(appender.list).anySatisfy((event) -> {
			assertThat(event.getLevel()).isEqualTo(Level.WARN);
			assertThat(event.getFormattedMessage()).contains("skill-knowledge-alignment").contains("procedural skip");
		});
	}

	@Test
	void aCompliantRunIsDelivered() {
		InMemoryBlackboard blackboard = new InMemoryBlackboard();
		bindSkillActivated(blackboard);
		blackboard.bind("scriptEvidence", Map.of("script", "inventory.py", "ran", true, "output", "total 42 lines"));

		RunOutcome outcome = runWith(delivering("The script printed a total of 42 lines.", blackboard));

		assertThat(outcome.success()).isTrue();
		assertThat(outcome.output()).isEqualTo("The script printed a total of 42 lines.");
	}

	private void bindSkillActivated(InMemoryBlackboard blackboard) {
		blackboard.bind("skillDirective",
				Map.of("skill", SKILL, "instructions", "Quote the figures the script printed."));
	}

	// The run through a mocked platform: the process the platform starts is the one the
	// test
	// dictates, so the delivered-output wiring under test is the real one. The ingested
	// source
	// carries the spec's real skill prescriptions; the source itself is never consulted
	// here.
	private RunOutcome runWith(AgentProcess process) {
		AgentPlatform platform = mock(AgentPlatform.class);
		when(platform.runAgentFrom(any(Agent.class), any(ProcessOptions.class), anyMap())).thenReturn(process);
		RuntimeCore core = new RuntimeCore(platform);
		IngestedSource ingested = new IngestedSource(null, List.of(spec()), List.of(), agent(), null,
				this.prescriptions);
		return core.run(ingested, GOAL, "carry the task through", null, TrustTier.HIGH);
	}

	private static AgentProcess delivering(String reply, InMemoryBlackboard blackboard) {
		AgentProcess process = mock(AgentProcess.class);
		when(process.getStatus()).thenReturn(AgentProcessStatusCode.COMPLETED);
		when(process.lastResult()).thenReturn(reply);
		when(process.getBlackboard()).thenReturn(blackboard);
		return process;
	}

	private static AgentSpec spec() {
		return new AgentSpec(new AgentSpecManifest(SPEC, "1.0.0"),
				GoalStepSpec.exportedGoal(GOAL, DESCRIPTION, "String"), null, List.of(), List.of(), List.of(),
				List.of());
	}

	private static Agent agent() {
		return new Agent("skill-first-agent-test", "test", "0.1.0", "The alignment test agent",
				Set.of(Goal.createInstance(DESCRIPTION, String.class, GOAL)), List.of(), Set.of(), null);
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

}
