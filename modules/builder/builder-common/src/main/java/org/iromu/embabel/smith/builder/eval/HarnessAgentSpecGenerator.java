/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.nio.file.Path;

import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.builder.core.BuilderAgentSpecPaths;

public class HarnessAgentSpecGenerator extends AgenticAgentSpecGenerator {

	public static Path builderSpec() {
		return BuilderAgentSpecPaths.directory("builder-harness");
	}

	public HarnessAgentSpecGenerator(InvokerFactory invokers, AgentPlatform platform) {
		super(invokers, platform, builderSpec(), "harness");
	}

}
