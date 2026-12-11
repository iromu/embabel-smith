/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import dev.tamboui.toolkit.Toolkit;
import dev.tamboui.toolkit.event.EventResult;
import dev.tamboui.toolkit.event.GlobalEventHandler;
import dev.tamboui.tui.event.Event;
import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import dev.tamboui.widgets.input.TextInputState;

final class TuiKeyHandler implements GlobalEventHandler {

	private final TuiSession session;

	private final TextInputState input;

	private final Runnable quit;

	TuiKeyHandler(TuiSession session, TextInputState input, Runnable quit) {
		this.session = session;
		this.input = input;
		this.quit = quit;
	}

	@Override
	public EventResult handle(Event event) {
		if (!(event instanceof KeyEvent key) || key.isRelease()) {
			return EventResult.UNHANDLED;
		}
		if (key.isCtrlC()) {
			this.quit.run();
			return EventResult.HANDLED;
		}
		return switch (this.session.screen()) {
			case GOALS -> goalsKey(key);
			case INPUT -> inputKey(key);
			case RUN -> runKey(key);
			case HISTORY -> historyKey(key);
		};
	}

	private EventResult goalsKey(KeyEvent key) {
		if (key.isKey(KeyCode.UP)) {
			this.session.goalUp();
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.DOWN)) {
			this.session.goalDown();
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.ENTER)) {
			this.session.openGoal();
			this.input.clear();
			return EventResult.HANDLED;
		}
		if (key.isChar('q')) {
			this.quit.run();
			return EventResult.HANDLED;
		}
		return EventResult.UNHANDLED;
	}

	private EventResult inputKey(KeyEvent key) {
		if (key.isKey(KeyCode.ENTER)) {
			this.session.submitInput(this.input.text());
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.ESCAPE)) {
			this.session.backToGoals();
			this.input.clear();
			return EventResult.HANDLED;
		}
		return Toolkit.handleTextInputKey(this.input, key) ? EventResult.HANDLED : EventResult.UNHANDLED;
	}

	private EventResult runKey(KeyEvent key) {
		if (this.session.isRunning()) {
			// No keys while a run is in flight: there is no cancellation seam.
			return EventResult.UNHANDLED;
		}
		if (key.isChar('h')) {
			this.session.openHistory();
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.ENTER) || key.isKey(KeyCode.ESCAPE)) {
			this.session.backToGoals();
			return EventResult.HANDLED;
		}
		if (key.isChar('q')) {
			this.quit.run();
			return EventResult.HANDLED;
		}
		return EventResult.UNHANDLED;
	}

	private EventResult historyKey(KeyEvent key) {
		if (key.isKey(KeyCode.UP)) {
			this.session.historyUp();
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.DOWN)) {
			this.session.historyDown();
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.ENTER)) {
			this.session.viewHistorySelection();
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.ESCAPE)) {
			this.session.backToGoals();
			return EventResult.HANDLED;
		}
		if (key.isChar('q')) {
			this.quit.run();
			return EventResult.HANDLED;
		}
		return EventResult.UNHANDLED;
	}

}
