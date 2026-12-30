/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.core.AgentScope;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.core.ProcessOptions;
import com.embabel.agent.spec.model.BackgroundMessage;
import org.iromu.embabel.smith.builder.core.BuilderAgentSpecPaths;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// A DynamicType goal is answered as a raw property Map (the platform's callLlmWithDynamicType reads into Map), so the invoker must unwrap that content rather than render the wrapper.
class GoalOutputReadBackTest {

	/**
	 * The spec {@code --flow spec} deploys, read from the classpath as the shipped
	 * contract.
	 */
	private static final Path SPEC_DIR = BuilderAgentSpecPaths.directory("builder-spec-one-shot");

	/** The spec text the value type's single {@code string} property carries. */
	private static final String SPEC_TEXT = """
			{"manifest": {"name": "drafted", "version": "1.0.0"}, "goal": null, "steps": [], "types": []}""";

	private static AgentSpecInvoker invokerEndingWith(Object goalOutput) throws IOException {
		AgentSpec spec = new AgentSpecReader().read(SPEC_DIR);
		AgentPlatform platform = mock(AgentPlatform.class);
		when(platform.plus(any(DataDictionary.class))).thenAnswer((invocation) -> invocation.getArgument(0));
		when(platform.deploy(any(AgentScope.class))).thenReturn(platform);
		AgentProcess process = mock(AgentProcess.class);
		when(process.getStatus()).thenReturn(AgentProcessStatusCode.COMPLETED);
		when(process.lastResult()).thenReturn(goalOutput);
		when(platform.runAgentFrom(any(Agent.class), any(ProcessOptions.class), any())).thenReturn(process);
		return new AgentSpecInvokerFactory(platform).invokerFor(spec);
	}

	@Test
	void theContentOfAValueTypeGoalOutputIsItsBoundStringRatherThanTheRenderedMapAroundIt() throws IOException {
		AgentSpecInvoker invoker = invokerEndingWith(Map.of("json", SPEC_TEXT));

		assertThat(invoker.invoke("Ship orders end to end")).as("what the spec flow parses as the draft")
			.isEqualTo(SPEC_TEXT);
	}

	@Test
	void aBackgroundMessageGoalOutputStillYieldsItsContent() throws IOException {
		AgentSpecInvoker invoker = invokerEndingWith(new BackgroundMessage("the answer"));

		assertThat(invoker.invoke("Ship orders end to end")).isEqualTo("the answer");
	}

}
