/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.core.AgentScope;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.core.ProcessOptions;
import com.embabel.agent.spec.model.BackgroundMessage;
import org.iromu.embabel.smith.builder.BuildObserver;
import org.iromu.embabel.smith.builder.core.BuilderAgentSpecPaths;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// The platform's data binding throws when the model answers prose where the goal's JSON is
// expected, and its retries exhaust into the run's caller: the invoker must read that as
// "this eval task produced no output", not let the run's exception become the build's.
class EvalRunFailureTest {

	private static final Path SPEC_DIR = BuilderAgentSpecPaths.directory("builder-spec-one-shot");

	@Test
	void aRunThePlatformRefusesLeavesTheEvalTaskWithoutOutputAndSaysWhy() throws IOException {
		AgentSpec spec = new AgentSpecReader().read(SPEC_DIR);
		AgentPlatform platform = mock(AgentPlatform.class);
		when(platform.plus(any(DataDictionary.class))).thenAnswer((invocation) -> invocation.getArgument(0));
		when(platform.deploy(any(AgentScope.class))).thenReturn(platform);
		when(platform.runAgentFrom(any(Agent.class), any(ProcessOptions.class), any()))
			.thenThrow(new IllegalStateException(
					"Unrecognized token 'Oh': was expecting (JSON String, Number, Array, Object)"));
		List<String> events = new ArrayList<>();
		BuildObserver observer = new BuildObserver() {
			@Override
			public void stage(String stage, StageState state, long elapsedMillis) {
			}

			@Override
			public void event(String kind, String message) {
				events.add(kind + ": " + message);
			}
		};

		AgentSpecInvoker invoker = new AgentSpecInvokerFactory(platform).invokerFor(spec, null, observer);

		assertThat(invoker.invoke("Ship orders end to end")).as("a refused run is no output").isNull();
		assertThat(events).anyMatch((e) -> e.startsWith("eval: the eval run failed:"))
			.anyMatch((e) -> e.contains("Unrecognized token 'Oh'"));
	}

	@Test
	void aRunThatCompletesStillYieldsItsGoalOutput() throws IOException {
		AgentSpec spec = new AgentSpecReader().read(SPEC_DIR);
		AgentPlatform platform = mock(AgentPlatform.class);
		when(platform.plus(any(DataDictionary.class))).thenAnswer((invocation) -> invocation.getArgument(0));
		when(platform.deploy(any(AgentScope.class))).thenReturn(platform);
		AgentProcess process = mock(AgentProcess.class);
		when(process.getStatus()).thenReturn(AgentProcessStatusCode.COMPLETED);
		when(process.lastResult()).thenReturn(new BackgroundMessage("the answer"));
		when(platform.runAgentFrom(any(Agent.class), any(ProcessOptions.class), any())).thenReturn(process);

		AgentSpecInvoker invoker = new AgentSpecInvokerFactory(platform).invokerFor(spec);

		assertThat(invoker.invoke("Ship orders end to end")).isEqualTo("the answer");
	}

}
