/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import org.iromu.embabel.smith.builder.BuildObserver;
import org.iromu.embabel.smith.specformat.model.AgentSpec;

@FunctionalInterface
public interface InvokerFactory {

	AgentSpecInvoker invokerFor(AgentSpec pack);

	// The default ignores the model — a fake invoker answers for any model.
	default AgentSpecInvoker invokerFor(AgentSpec pack, String model) {
		return invokerFor(pack);
	}

	// Observability is the real factory's job; a fake invoker runs unwatched.
	default AgentSpecInvoker invokerFor(AgentSpec pack, String model, BuildObserver observer) {
		return invokerFor(pack, model);
	}

}
