/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;

// Session state, free of terminal types so the screens test without a terminal.
final class TuiSession {

	private final String sourceUri;

	private final TrustTier tier;

	private final List<TuiGoalListing.RunnableGoal> goals;

	private final TuiRunExecutor executor;

	private Screen screen = Screen.GOALS;

	private int goalIndex;

	private TuiGoalListing.RunnableGoal activeGoal;

	private String formError;

	private CompletableFuture<AgentSpecRunService.RunResult> inFlight;

	private SessionRun viewed;

	private final List<SessionRun> history = new ArrayList<>();

	private int historyIndex;

	private final Set<String> expandedFields = new HashSet<>();

	private int collapsibleSelection;

	private int responseScroll;

	TuiSession(String sourceUri, TrustTier tier, List<TuiGoalListing.RunnableGoal> goals, TuiRunExecutor executor) {
		this.sourceUri = sourceUri;
		this.tier = tier;
		this.goals = goals;
		this.executor = executor;
	}

	List<TuiGoalListing.RunnableGoal> goals() {
		return this.goals;
	}

	Screen screen() {
		return this.screen;
	}

	String sourceUri() {
		return this.sourceUri;
	}

	int goalIndex() {
		return this.goalIndex;
	}

	TuiGoalListing.RunnableGoal activeGoal() {
		return this.activeGoal;
	}

	String formError() {
		return this.formError;
	}

	SessionRun viewed() {
		return this.viewed;
	}

	List<SessionRun> history() {
		return this.history;
	}

	int historyIndex() {
		return this.historyIndex;
	}

	Set<String> expandedFields() {
		return this.expandedFields;
	}

	int collapsibleSelection() {
		return this.collapsibleSelection;
	}

	int responseScroll() {
		return this.responseScroll;
	}

	void moveCollapsible(int delta, List<String> collapsibles) {
		if (collapsibles.isEmpty()) {
			return;
		}
		this.collapsibleSelection = Math.max(0, Math.min(collapsibles.size() - 1, this.collapsibleSelection + delta));
	}

	void toggleCollapsible(List<String> collapsibles) {
		if (collapsibles.isEmpty()) {
			return;
		}
		var field = collapsibles.get(Math.min(this.collapsibleSelection, collapsibles.size() - 1));
		if (!this.expandedFields.remove(field)) {
			this.expandedFields.add(field);
		}
	}

	// The response area scrolls over whole fields; the key handler passes the declared
	// field count as the bound.
	void scrollResponse(int delta, int fieldCount) {
		if (fieldCount <= 0) {
			return;
		}
		this.responseScroll = Math.max(0, Math.min(fieldCount - 1, this.responseScroll + delta));
	}

	boolean isRunning() {
		return this.inFlight != null;
	}

	void goalUp() {
		this.goalIndex = Math.max(0, this.goalIndex - 1);
	}

	void goalDown() {
		if (this.goals.isEmpty()) {
			return;
		}
		this.goalIndex = Math.min(this.goals.size() - 1, this.goalIndex + 1);
	}

	void openGoal() {
		if (this.goals.isEmpty()) {
			return;
		}
		this.activeGoal = this.goals.get(this.goalIndex);
		this.formError = null;
		this.screen = Screen.INPUT;
	}

	boolean submitInput(String input) {
		if (this.activeGoal.requiresInput() && input.isBlank()) {
			this.formError = "Goal '" + this.activeGoal.name() + "' needs input — the run was not started";
			return false;
		}
		this.inFlight = this.executor.submit(this.sourceUri, this.activeGoal.name(), input, this.tier);
		this.viewed = null;
		this.screen = Screen.RUN;
		return true;
	}

	// Called from the render loop: the session changes only on the UI's own thread.
	void pollRun() {
		if ((this.inFlight == null) || !this.inFlight.isDone()) {
			return;
		}
		var future = this.inFlight;
		this.inFlight = null;
		var run = new SessionRun(this.activeGoal.name(), outcomeOf(future));
		this.history.add(run);
		this.viewed = run;
		resetResponseState();
	}

	private static AgentSpecRunService.RunResult outcomeOf(CompletableFuture<AgentSpecRunService.RunResult> future) {
		try {
			return future.join();
		}
		catch (CompletionException ex) {
			return new AgentSpecRunService.RunResult(false, null, String.valueOf(ex.getCause()), null);
		}
	}

	// A new result names its own fields; the previous result's expansion and scroll
	// offset are not carried over.
	private void resetResponseState() {
		this.expandedFields.clear();
		this.collapsibleSelection = 0;
		this.responseScroll = 0;
	}

	void backToGoals() {
		if (isRunning()) {
			return;
		}
		this.screen = Screen.GOALS;
		this.formError = null;
	}

	void openHistory() {
		if (isRunning() || this.history.isEmpty()) {
			return;
		}
		this.historyIndex = this.history.size() - 1;
		this.screen = Screen.HISTORY;
	}

	void historyUp() {
		this.historyIndex = Math.max(0, this.historyIndex - 1);
	}

	void historyDown() {
		this.historyIndex = Math.min(this.history.size() - 1, this.historyIndex + 1);
	}

	void viewHistorySelection() {
		if (isRunning() || this.history.isEmpty()) {
			return;
		}
		this.viewed = this.history.get(this.historyIndex);
		this.screen = Screen.RUN;
		resetResponseState();
	}

	enum Screen {

		GOALS, INPUT, RUN, HISTORY

	}

	record SessionRun(String goalName, AgentSpecRunService.RunResult result) {
	}

}
