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

	// One page of the transcript, in blocks.
	private static final int PAGE_STEP = 5;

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
		return chatKey(key);
	}

	private EventResult chatKey(KeyEvent key) {
		var text = this.input.text();
		if (text.startsWith("/")) {
			return slashKey(key, text.substring(1));
		}
		if (key.hasCtrl() && key.isChar('e')) {
			this.session.toggleFocusedField();
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.TAB)) {
			this.session.moveFieldFocus(key.hasShift() ? -1 : 1);
			return EventResult.HANDLED;
		}
		if (key.isUp()) {
			this.session.scrollTranscript(-1);
			return EventResult.HANDLED;
		}
		if (key.isDown()) {
			this.session.scrollTranscript(1);
			return EventResult.HANDLED;
		}
		if (key.isPageUp()) {
			this.session.scrollTranscript(-PAGE_STEP);
			return EventResult.HANDLED;
		}
		if (key.isPageDown()) {
			this.session.scrollTranscript(PAGE_STEP);
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.ENTER)) {
			if (this.session.submit(text)) {
				this.input.clear();
			}
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.ESCAPE)) {
			this.input.clear();
			return EventResult.HANDLED;
		}
		return editKey(key);
	}

	private EventResult slashKey(KeyEvent key, String fragment) {
		var matches = this.session.slashMatches(fragment);
		if (key.isUp()) {
			this.session.moveSlash(-1, matches.size());
			return EventResult.HANDLED;
		}
		if (key.isDown()) {
			this.session.moveSlash(1, matches.size());
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.ENTER)) {
			if (!matches.isEmpty()) {
				this.session.acceptSlashGoal(matches.get(Math.min(this.session.slashSelection(), matches.size() - 1)));
				this.input.clear();
			}
			return EventResult.HANDLED;
		}
		if (key.isKey(KeyCode.ESCAPE)) {
			this.input.clear();
			return EventResult.HANDLED;
		}
		return editKey(key);
	}

	// Typing, backspace and the cursor keys edit the composer; the transcript's scroll
	// and
	// the menu's navigation never reach here.
	private EventResult editKey(KeyEvent key) {
		return Toolkit.handleTextInputKey(this.input, key) ? EventResult.HANDLED : EventResult.UNHANDLED;
	}

}
