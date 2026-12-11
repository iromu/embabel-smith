/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.Budget;
import com.embabel.agent.core.EarlyTerminationPolicy;
import com.embabel.agent.core.Usage;

import org.springframework.core.env.Environment;

public final class RunBounds {

	/**
	 * Property naming the cost ceiling, in the same unit as {@link Budget#getCost()} — a
	 * spend, so it takes a decimal.
	 */
	public static final String COST_PROPERTY = "embabel-smith.runs.budget.cost";

	/**
	 * Property naming how many actions one run may invoke.
	 */
	public static final String ACTIONS_PROPERTY = "embabel-smith.runs.budget.actions";

	/**
	 * Property naming how many tokens one run may spend.
	 */
	public static final String TOKENS_PROPERTY = "embabel-smith.runs.budget.tokens";

	private RunBounds() {
	}

	public static Budget budget(Environment environment) {
		double cost = environment.getProperty(COST_PROPERTY, Double.class, Budget.DEFAULT_COST_LIMIT).doubleValue();
		int actions = environment.getProperty(ACTIONS_PROPERTY, Integer.class, Budget.DEFAULT_ACTION_LIMIT).intValue();
		int tokens = environment.getProperty(TOKENS_PROPERTY, Integer.class, Budget.DEFAULT_TOKEN_LIMIT).intValue();
		// The untouched boot returns the platform's object rather than an equal copy, so
		// "configuring nothing changes nothing" is checkable by identity and not only by
		// three numbers that happen to agree.
		if (cost == Budget.DEFAULT_COST_LIMIT && actions == Budget.DEFAULT_ACTION_LIMIT
				&& tokens == Budget.DEFAULT_TOKEN_LIMIT) {
			return Budget.DEFAULT;
		}
		return new Budget(cost, actions, tokens);
	}

	// Only an early-termination policy stops a run on 1.5.4 — a written Budget alone is
	// measured, not enforced.
	public static EarlyTerminationPolicy terminationPolicy(Budget budget) {
		if (Budget.DEFAULT.equals(budget)) {
			return null;
		}
		// The three policy classes are internal to the platform package, so the factories
		// on the interface are the way a host asks for them; `firstOf` composes rather
		// than replaces, which is what lets the stuck policy stay in force alongside
		// these.
		return EarlyTerminationPolicy.firstOf(EarlyTerminationPolicy.maxActions(budget.getActions()),
				EarlyTerminationPolicy.maxTokens(budget.getTokens()),
				EarlyTerminationPolicy.hardBudgetLimit(budget.getCost()));
	}

	static String stopReached(AgentProcess process, Budget budget) {
		return boundReached(budget, process.totalCost(), tokensOf(process), process.getHistory().size());
	}

	static String boundReached(Budget budget, double cost, int tokens, int actions) {
		List<String> reached = new ArrayList<>(3);
		if (actions >= budget.getActions()) {
			reached.add("its action bound (" + actions + " actions of a limit of " + budget.getActions() + ")");
		}
		if (tokens >= budget.getTokens()) {
			reached.add("its token bound (" + tokens + " tokens of a limit of " + budget.getTokens() + ")");
		}
		if (cost >= budget.getCost()) {
			reached.add(String.format(Locale.ROOT, "its cost bound (%.2f of a limit of %.2f)", cost, budget.getCost()));
		}
		if (reached.isEmpty()) {
			return "";
		}
		return "Run usage reached " + String.join(" and ", reached)
				+ ", which the status code cannot say: no status names a bound.";
	}

	// Usage.getTotalTokens() is nullable — a provider reporting no usage leaves it null,
	// counted as spent nothing.
	private static int tokensOf(AgentProcess process) {
		Usage usage = process.totalUsage();
		Integer total = usage.getTotalTokens();
		return (total != null) ? total.intValue() : 0;
	}

}
