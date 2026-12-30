/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import org.iromu.embabel.smith.builder.BuildObserver;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

@FunctionalInterface
public interface MultiAgentSpecInvokerFactory {

	AgentSpecInvoker invokerFor(MultiAgentSpec multiAgentSpec);

	default AgentSpecInvoker invokerFor(MultiAgentSpec multiAgentSpec, String model) {
		return invokerFor(multiAgentSpec);
	}

	default AgentSpecInvoker invokerFor(MultiAgentSpec multiAgentSpec, String model, BuildObserver observer) {
		return invokerFor(multiAgentSpec, model);
	}

}
