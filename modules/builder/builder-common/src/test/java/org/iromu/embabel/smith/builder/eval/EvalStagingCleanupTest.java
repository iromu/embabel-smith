/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentScope;
import com.embabel.agent.core.DataDictionary;
import org.iromu.embabel.smith.builder.core.BuilderAgentSpecPaths;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// The eval staging's two lifetimes: the assembler reads the staged spec dirs eagerly, so
// they are dead weight once assemble has run and must not outlive the invocation; the
// steps directory backs the deployed agent's lazily-read repository and must outlive it.
class EvalStagingCleanupTest {

	@Test
	void theStagedSpecsDoNotOutliveTheInvocationWhileTheStepsDirectoryDoes() throws IOException {
		AgentSpec spec = new AgentSpecReader().read(BuilderAgentSpecPaths.directory("builder-spec-one-shot"));
		AgentPlatform platform = mock(AgentPlatform.class);
		when(platform.plus(any(DataDictionary.class))).thenAnswer((invocation) -> invocation.getArgument(0));
		when(platform.deploy(any(AgentScope.class))).thenReturn(platform);

		Set<Path> specsBefore = stagedDirs("builder-eval-spec-");
		Set<Path> stepsBefore = stagedDirs("builder-eval-steps-");

		new AgentSpecInvokerFactory(platform).invokerFor(spec);

		assertThat(stagedDirs("builder-eval-spec-")).isEqualTo(specsBefore);
		Set<Path> stepsAfter = stagedDirs("builder-eval-steps-");
		stepsAfter.removeAll(stepsBefore);
		assertThat(stepsAfter).hasSize(1);
	}

	private static Set<Path> stagedDirs(String prefix) throws IOException {
		try (Stream<Path> entries = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
			return entries.filter((entry) -> entry.getFileName().toString().startsWith(prefix))
				.collect(Collectors.toSet());
		}
	}

}
