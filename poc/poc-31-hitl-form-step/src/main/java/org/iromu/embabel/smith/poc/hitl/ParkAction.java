/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.hitl;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import com.embabel.agent.core.ActionQos;
import com.embabel.agent.core.ActionRunner;
import com.embabel.agent.core.ActionStatus;
import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.IoBinding;
import com.embabel.agent.core.ProcessContext;
import com.embabel.agent.core.hitl.AwaitableResponseException;
import com.embabel.agent.core.support.AbstractAction;

/**
 * The action a form step compiles to: it owns nothing but the awaitable, and its
 * execution parks the run by throwing AwaitableResponseException — the one catch
 * ActionRunner makes type-agnostically, which is the whole of the platform's park
 * mechanism. Everything dynamic about the HITL leg therefore lives in the awaitable, not
 * in the action.
 *
 * @author Ivan Rodriguez
 */
public class ParkAction extends AbstractAction {

	private final DynamicFormAwaitable awaitable;

	public ParkAction(String name, DynamicFormAwaitable awaitable, Set<IoBinding> outputs) {
		super(name, name, List.of(), List.of(), (worldState) -> 0.0, (worldState) -> 0.0, Set.of(), outputs, Set.of(),
				false, false, false, new ActionQos());
		this.awaitable = awaitable;
	}

	@Override
	public ActionStatus execute(ProcessContext processContext) {
		return ActionRunner.Companion.execute(processContext, () -> {
			throw new AwaitableResponseException(this.awaitable);
		});
	}

	@Override
	public Collection<DomainType> getDomainTypes() {
		return List.of(this.awaitable.getType());
	}

	@Override
	public Set<String> referencedInputProperties(String variable) {
		return Set.of();
	}

}
