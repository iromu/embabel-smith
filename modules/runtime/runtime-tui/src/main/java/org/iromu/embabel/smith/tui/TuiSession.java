/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;

// Session state, free of terminal types so the chat test without a terminal. The surface
// is one chat: a transcript of turns, a slash menu that picks the goal, the composer text
// the caller holds, and the scroll and field-focus offsets the element tree cannot keep
// because it is rebuilt every frame.
final class TuiSession {

	private final String sourceUri;

	private final TrustTier tier;

	private final List<TuiGoalListing.RunnableGoal> goals;

	private final TuiRunExecutor executor;

	private final List<SessionTurn> transcript = new ArrayList<>();

	private TuiGoalListing.RunnableGoal activeGoal;

	private String formError;

	private CompletableFuture<AgentSpecRunService.RunResult> inFlight;

	private int transcriptScroll;

	private int fieldFocus;

	private int slashSelection;

	TuiSession(String sourceUri, TrustTier tier, List<TuiGoalListing.RunnableGoal> goals, TuiRunExecutor executor) {
		this.sourceUri = sourceUri;
		this.tier = tier;
		this.goals = goals;
		this.executor = executor;
	}

	List<TuiGoalListing.RunnableGoal> goals() {
		return this.goals;
	}

	String sourceUri() {
		return this.sourceUri;
	}

	TuiGoalListing.RunnableGoal activeGoal() {
		return this.activeGoal;
	}

	String formError() {
		return this.formError;
	}

	boolean isRunning() {
		return this.inFlight != null;
	}

	List<SessionTurn> transcript() {
		return this.transcript;
	}

	// The run the composer holds starts only with a goal, an input the goal needs, and no
	// run already in flight; a refusal names itself in formError and starts nothing.
	boolean submit(String input) {
		this.formError = null;
		if (isRunning()) {
			this.formError = "A run is in flight — wait for it to land";
			return false;
		}
		if (this.activeGoal == null) {
			this.formError = "Pick a goal first — type / and choose one";
			return false;
		}
		if (this.activeGoal.requiresInput() && input.isBlank()) {
			this.formError = "Goal '" + this.activeGoal.name() + "' needs input — the run was not started";
			return false;
		}
		this.transcript.add(new SessionTurn(this.activeGoal.name(), true, input, null));
		this.transcript.add(new SessionTurn(this.activeGoal.name(), false, null, null));
		this.inFlight = this.executor.submit(this.sourceUri, this.activeGoal.name(), input, this.tier);
		pinToNewest();
		return true;
	}

	// Called from the render loop: the session changes only on the UI's own thread. The
	// pending turn carries the result once the run lands, and the view pins to it.
	void pollRun() {
		if ((this.inFlight == null) || !this.inFlight.isDone()) {
			return;
		}
		var future = this.inFlight;
		this.inFlight = null;
		var result = outcomeOf(future);
		this.transcript.getLast().complete(result);
		this.formError = null;
		this.fieldFocus = 0;
		pinToNewest();
	}

	private static AgentSpecRunService.RunResult outcomeOf(CompletableFuture<AgentSpecRunService.RunResult> future) {
		try {
			return future.join();
		}
		catch (CompletionException ex) {
			return new AgentSpecRunService.RunResult(false, null, String.valueOf(ex.getCause()), null);
		}
	}

	// The transcript scrolls over whole blocks — a turn's heading and each of its fields
	// — so the bound is the block count, not a row count.
	int transcriptScroll() {
		return this.transcriptScroll;
	}

	int transcriptBlockCount() {
		var count = 0;
		for (var turn : this.transcript) {
			count += blocksOf(turn);
		}
		return count;
	}

	void scrollTranscript(int delta) {
		var top = Math.max(0, transcriptBlockCount() - 1);
		this.transcriptScroll = Math.max(0, Math.min(top, this.transcriptScroll + delta));
	}

	// A new turn brings itself into view at the top of the transcript area.
	private void pinToNewest() {
		if (this.transcript.isEmpty()) {
			this.transcriptScroll = 0;
			return;
		}
		this.transcriptScroll = Math.max(0, transcriptBlockCount() - blocksOf(this.transcript.getLast()));
	}

	private static int blocksOf(SessionTurn turn) {
		if (turn.user() || turn.pending()) {
			return 1;
		}
		var fields = ResponseRenderer.responseFields(turn.result());
		return fields.isEmpty() ? 1 : fields.size() + 2;
	}

	// Tab lands on the collapsible fields across the whole transcript, in turn order; the
	// focused one is the toggle target and the one the collapsed summary highlights.
	int fieldFocus() {
		return this.fieldFocus;
	}

	List<CollapsibleField> collapsibleFields() {
		var fields = new ArrayList<CollapsibleField>();
		for (var turn : this.transcript) {
			if (turn.pending()) {
				continue;
			}
			for (var name : ResponseRenderer.collapsibleFields(turn.result())) {
				fields.add(new CollapsibleField(turn, name));
			}
		}
		return fields;
	}

	void moveFieldFocus(int delta) {
		var count = collapsibleFields().size();
		if (count == 0) {
			this.fieldFocus = 0;
			return;
		}
		this.fieldFocus = Math.max(0, Math.min(count - 1, this.fieldFocus + delta));
	}

	String focusedCollapsible() {
		var fields = collapsibleFields();
		return fields.isEmpty() ? null : fields.get(Math.min(this.fieldFocus, fields.size() - 1)).field();
	}

	void toggleFocusedField() {
		var fields = collapsibleFields();
		if (fields.isEmpty()) {
			return;
		}
		var focused = fields.get(Math.min(this.fieldFocus, fields.size() - 1));
		if (!focused.turn().expanded().remove(focused.field())) {
			focused.turn().expanded().add(focused.field());
		}
	}

	// The slash menu reads the goal names under whatever follows the "/", and the
	// selection clamps to the matches.
	List<TuiGoalListing.RunnableGoal> slashMatches(String fragment) {
		var needle = fragment.toLowerCase(Locale.ROOT);
		return this.goals.stream().filter((goal) -> goal.name().toLowerCase(Locale.ROOT).startsWith(needle)).toList();
	}

	int slashSelection() {
		return this.slashSelection;
	}

	void moveSlash(int delta, int matchCount) {
		if (matchCount == 0) {
			this.slashSelection = 0;
			return;
		}
		this.slashSelection = Math.max(0, Math.min(matchCount - 1, this.slashSelection + delta));
	}

	void acceptSlashGoal(TuiGoalListing.RunnableGoal goal) {
		this.activeGoal = goal;
		this.formError = null;
		this.slashSelection = 0;
	}

	record CollapsibleField(SessionTurn turn, String field) {
	}

	// A turn in the transcript: a user message, or the engine's answer. The assistant
	// turn
	// starts pending and carries its result and per-field expansion once it lands.
	static final class SessionTurn {

		private final String goalName;

		private final boolean user;

		private final String input;

		private AgentSpecRunService.RunResult result;

		private final Set<String> expanded = new HashSet<>();

		SessionTurn(String goalName, boolean user, String input, AgentSpecRunService.RunResult result) {
			this.goalName = goalName;
			this.user = user;
			this.input = input;
			this.result = result;
		}

		String goalName() {
			return this.goalName;
		}

		boolean user() {
			return this.user;
		}

		String input() {
			return this.input;
		}

		AgentSpecRunService.RunResult result() {
			return this.result;
		}

		Set<String> expanded() {
			return this.expanded;
		}

		boolean pending() {
			return !this.user && (this.result == null);
		}

		void complete(AgentSpecRunService.RunResult result) {
			this.result = result;
		}

	}

}
