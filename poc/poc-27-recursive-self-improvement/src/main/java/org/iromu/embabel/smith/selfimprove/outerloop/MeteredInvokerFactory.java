/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.outerloop;

import org.iromu.embabel.smith.builder.eval.AgentSpecInvoker;
import org.iromu.embabel.smith.builder.eval.InvokerFactory;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.selfimprove.innerloop.ModelCallMeter;

/**
 * An {@link InvokerFactory} that charges every model call to a {@link ModelCallMeter} as
 * it happens.
 *
 * @author Ivan Rodriguez
 */
// One counted call is not one model call: one invocation counts once however many steps
// its pack runs.
public final class MeteredInvokerFactory implements InvokerFactory {

	private final InvokerFactory delegate;

	private final ModelCallMeter meter;

	/**
	 * Wraps a factory so its calls are counted.
	 * @param delegate the factory that actually produces invokers
	 * @param meter the counter every call is charged to
	 */
	public MeteredInvokerFactory(InvokerFactory delegate, ModelCallMeter meter) {
		this.delegate = delegate;
		this.meter = meter;
	}

	/**
	 * {@inheritDoc}
	 * @param pack the pack to deploy
	 * @return an invoker charging every call to the meter.
	 */
	@Override
	public AgentSpecInvoker invokerFor(AgentSpec pack) {
		return metered(this.delegate.invokerFor(pack));
	}

	/**
	 * {@inheritDoc}
	 * @param pack the pack to deploy
	 * @param model the LLM the pack's steps should run on
	 * @return an invoker charging every call to the meter.
	 */
	@Override
	public AgentSpecInvoker invokerFor(AgentSpec pack, String model) {
		return metered(this.delegate.invokerFor(pack, model));
	}

	private AgentSpecInvoker metered(AgentSpecInvoker fresh) {
		return (input) -> this.meter.counted(() -> fresh.invoke(input));
	}

}
