/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.Budget;
import com.embabel.agent.core.EarlyTerminationPolicy;
import com.embabel.agent.core.Usage;

import org.springframework.core.env.Environment;

/**
 * The bounds a run is given, and the sentence that says one of them was reached.
 *
 * <p>
 * <b>Why the bounds are written down at all.</b> {@code ProcessOptions.DEFAULT} carries a
 * {@link Budget} — a cost ceiling, an action ceiling and a token ceiling — and a run that
 * never mentions one is silently running under whatever the platform picked. Those three
 * numbers decide when a run stops, which makes them part of the run's posture, and a
 * reader cannot see a default. So the runtime reads them from the environment and hands
 * them to the platform explicitly, with each unset property resolving to the platform's
 * own {@code DEFAULT_*} constant: configuring nothing changes nothing.
 *
 * <p>
 * <b>Why the stop is a comparison and not a status.</b> {@code AgentProcessStatusCode} is
 * {@code NOT_STARTED, RUNNING, COMPLETED, FAILED,
 * TERMINATED, KILLED, STUCK, WAITING, PAUSED} — there is no cost, token or action
 * variant, and none of the existing ones means "a bound ran out". So nothing a caller
 * reads off the process says which bound ended it, if any. What the process does expose
 * is the evidence: what it spent, in money, in tokens and in actions. The clause below
 * compares that evidence with the limits we asked the platform to enforce, and says so
 * when they meet. It is a statement about usage, not a claim to have observed the
 * platform's decision — the platform decides by its own early-termination policy, whose
 * verdict this status code cannot carry.
 *
 * @author Ivan Rodriguez
 */
public final class RunBounds {

	/**
	 * Property naming the cost ceiling, in the same unit as {@link Budget#getCost()} — a
	 * spend, so it takes a decimal.
	 */
	public static final String COST_PROPERTY = "smith.runs.budget.cost";

	/**
	 * Property naming how many actions one run may invoke.
	 */
	public static final String ACTIONS_PROPERTY = "smith.runs.budget.actions";

	/**
	 * Property naming how many tokens one run may spend.
	 */
	public static final String TOKENS_PROPERTY = "smith.runs.budget.tokens";

	private RunBounds() {
	}

	/**
	 * The budget as the boot wrote it, with every untouched bound left exactly as the
	 * platform had it.
	 * @param environment the boot's environment
	 * @return the configured budget, or the platform's own object when no bound is
	 * written down
	 */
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

	/**
	 * The policy that makes the budget's numbers stop a run.
	 *
	 * <p>
	 * <b>Why a policy is needed at all.</b> {@code ProcessOptions} carries a
	 * {@link Budget}, but on 1.5.4 nothing reads a budget limit to decide whether a run
	 * continues: the stop decisions live in {@code ProcessControl}'s
	 * {@code EarlyTerminationPolicy}, whose default stops a process only when it is
	 * stuck. A budget written down in {@code application.yml} is therefore, on its own, a
	 * number a run reports rather than a limit it obeys — measured, a cross-pack run
	 * completes unchanged under an action allowance of one and a cost ceiling of zero.
	 * This is what turns the three properties into enforcement.
	 *
	 * <p>
	 * <b>Why an untouched boot gets nothing.</b> Every run has always had the platform's
	 * stuck policy; adding the platform's own default numbers as bounds would start
	 * stopping runs that were never promised a ceiling. So only an operator who moved a
	 * knob gets this, and it is added alongside the stuck policy rather than replacing
	 * it.
	 * @param budget the budget in force for this run
	 * @return the policy to add, or {@code null} to leave the platform's own in place
	 */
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

	/**
	 * What the run spent, against the limits it was given.
	 * @param process the executed process
	 * @param budget the budget the run was handed
	 * @return the clause naming each bound whose limit the run reached, or empty when it
	 * stayed under all three
	 */
	static String stopReached(AgentProcess process, Budget budget) {
		return boundReached(budget, process.totalCost(), tokensOf(process), process.getHistory().size());
	}

	/**
	 * The comparison on its own, without a process to read it from.
	 * @param budget the limits in force
	 * @param cost what the run spent
	 * @param tokens what the run spent, in tokens
	 * @param actions how many actions the run invoked
	 * @return the clause, or empty
	 */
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

	/**
	 * Tokens spent by a run. The platform's {@link Usage#getTotalTokens()} is nullable —
	 * a provider that reports no usage leaves it null — and a null is a run that spent
	 * nothing as far as a ceiling is concerned, not a number to fail on.
	 * @param process the executed process
	 * @return the token count, zero when the provider reported none
	 */
	private static int tokensOf(AgentProcess process) {
		Usage usage = process.totalUsage();
		Integer total = usage.getTotalTokens();
		return (total != null) ? total.intValue() : 0;
	}

}
