/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder.eval;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.ToolCallRequestEvent;
import com.embabel.agent.api.event.ToolLoopStartEvent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.smith.common.io.AgentSpecReader;
import com.embabel.smith.common.model.AgentSpec;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Live half of "the builder executes its own packs": the deployed drafting step is
 * <em>offered</em> the validator it declares (asserted — decided by shipped code), and
 * what the model then <em>called</em> (recorded only — not a property of this
 * repository). Rationale: docs/architecture/builder.md.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest
@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
class DeployedBuilderPackCallsValidatePackTest {

	/**
	 * Deliberately not a hard generation problem: the point is one pack call that can
	 * reach a tool.
	 */
	private static final String DESCRIPTION = "A specialty coffee subscription: a customer places a "
			+ "recurring order, the roastery roasts the beans for that order and logs the batch, "
			+ "quality control approves or rejects the batch, shipping picks a delivery date and "
			+ "dispatches the box, and the customer gets a renewal reminder before the next roast.";

	@Autowired
	AgentPlatform platform;

	@Autowired
	ToolCallRecordings recordings;

	@Test
	void theDeployedPackOffersTheValidatorToALiveModelWhichMayCallIt() throws IOException {
		assertThat(PackDrivenAgentSpecGenerator.builderPack().resolve("manifest.yml"))
			.as("pack directory %s exists on disk", PackDrivenAgentSpecGenerator.builderPack())
			.isRegularFile();
		this.recordings.reset();
		AgentSpec pack = new AgentSpecReader().read(PackDrivenAgentSpecGenerator.builderPack());

		// The production seam the pack flow uses, so the declared group resolves as it
		// does in a build.
		new AgentSpecInvokerFactory(this.platform).invokerFor(pack).invoke(DESCRIPTION);

		Set<String> offered = this.recordings.offeredToolNames();
		List<String> validatorArguments = this.recordings.validatorArguments();
		System.out.printf(
				"4.1 resolution: %s offered=%b to %d tool loop(s); called=%d with %s; " + "schema argument named %s%n",
				BuilderPackTools.VALIDATE_PACK, offered.contains(BuilderPackTools.VALIDATE_PACK),
				this.recordings.toolLoopCount(), validatorArguments.size(), validatorArguments,
				BuilderPackTools.SPEC_JSON);
		System.out.printf("4.1 resolution: every tool offered was %s; every tool called was %s%n", offered,
				this.recordings.calledToolNames());

		assertThat(this.recordings.toolLoopCount())
			.as("tool-loop events seen during the run — the same fan-out carries the tool-call "
					+ "event, so a dead recorder would fail here instead of reporting a clean zero")
			.isPositive();

		// Offered is decided by shipped code, so it is asserted; the call count above
		// stays a record.
		assertThat(offered)
			.as("%s was offered to none of the %d tool loop(s) this run started, so the step's "
					+ "`toolGroups: [validate]` resolved to nothing — a resolution failure at the "
					+ "ValidationToolGroup bean, not a model choice. Tools offered were %s.",
					BuilderPackTools.VALIDATE_PACK, this.recordings.toolLoopCount(), offered)
			.contains(BuilderPackTools.VALIDATE_PACK);
	}

	/**
	 * A bean rather than a hook in the builder: the platform composes every listener bean
	 * of its own accord, so the shipped code is untouched by the recording.
	 */
	@TestConfiguration
	static class ToolCallRecordingsConfiguration {

		@Bean
		ToolCallRecordings toolCallRecordings() {
			return new ToolCallRecordings();
		}

	}

	/**
	 * The platform's event stream rather than a wrapped tool body: a deployed
	 * {@code AgentScope} publishes no tool list to read back and no seam lets a test
	 * substitute a recording tool. Tools other than the validator are kept because "no
	 * tool at all" and "another tool instead" are different findings.
	 */
	static final class ToolCallRecordings implements AgenticEventListener {

		private final List<List<String>> offeredPerLoop = new CopyOnWriteArrayList<>();

		private final List<String> calledTools = new CopyOnWriteArrayList<>();

		private final List<String> validatorArguments = new CopyOnWriteArrayList<>();

		@Override
		public void onProcessEvent(AgentProcessEvent event) {
			if (event instanceof ToolLoopStartEvent start) {
				this.offeredPerLoop.add(List.copyOf(start.getToolNames()));
			}
			else if (event instanceof ToolCallRequestEvent call) {
				this.calledTools.add(call.getTool());
				if (BuilderPackTools.VALIDATE_PACK.equals(call.getTool())) {
					this.validatorArguments.add(String.valueOf(call.getToolInput()));
				}
			}
		}

		private int toolLoopCount() {
			return this.offeredPerLoop.size();
		}

		private Set<String> offeredToolNames() {
			Set<String> names = new LinkedHashSet<>();
			this.offeredPerLoop.forEach(names::addAll);
			return names;
		}

		private List<String> calledToolNames() {
			return List.copyOf(this.calledTools);
		}

		private List<String> validatorArguments() {
			return new ArrayList<>(this.validatorArguments);
		}

		private void reset() {
			this.offeredPerLoop.clear();
			this.calledTools.clear();
			this.validatorArguments.clear();
		}

	}

}
