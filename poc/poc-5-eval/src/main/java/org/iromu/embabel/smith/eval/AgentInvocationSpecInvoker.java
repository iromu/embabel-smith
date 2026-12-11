/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.eval;

import java.util.Map;

import com.embabel.agent.api.invocation.AgentInvocation;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.agent.spec.model.BackgroundMessage;

/**
 * The non-chat invocation path: runs the goal-type spec via AgentInvocation and returns
 * the goal output's content.
 *
 * @author Ivan Rodriguez
 */
public class AgentInvocationSpecInvoker implements SpecInvoker {

	private final AgentInvocation<BackgroundMessage> invocation;

	public AgentInvocationSpecInvoker(AgentInvocation<BackgroundMessage> invocation) {
		this.invocation = invocation;
	}

	@Override
	public String invoke(String input) {
		BackgroundMessage result = this.invocation.invoke(Map.of("userInput", new UserInput(input)));
		return (result != null) ? result.getContent() : null;
	}

}
