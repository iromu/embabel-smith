/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import org.iromu.embabel.smith.builder.BuildObserver;
import org.iromu.embabel.smith.specformat.model.AgentsPack;

@FunctionalInterface
public interface AgentsPackInvokerFactory {

	AgentSpecInvoker invokerFor(AgentsPack agentsPack);

	default AgentSpecInvoker invokerFor(AgentsPack agentsPack, String model) {
		return invokerFor(agentsPack);
	}

	default AgentSpecInvoker invokerFor(AgentsPack agentsPack, String model, BuildObserver observer) {
		return invokerFor(agentsPack, model);
	}

}
