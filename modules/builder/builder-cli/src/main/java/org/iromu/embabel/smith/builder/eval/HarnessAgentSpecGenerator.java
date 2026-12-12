/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.nio.file.Path;

import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.builder.core.BuilderPackPaths;

public class HarnessAgentSpecGenerator extends AgenticAgentSpecGenerator {

	public static Path builderPack() {
		return BuilderPackPaths.directory("builder-harness");
	}

	public HarnessAgentSpecGenerator(InvokerFactory invokers, AgentPlatform platform) {
		super(invokers, platform, builderPack(), "harness");
	}

}
