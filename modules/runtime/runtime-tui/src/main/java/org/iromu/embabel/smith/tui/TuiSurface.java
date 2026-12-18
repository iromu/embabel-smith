/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.tamboui.layout.Constraint;
import dev.tamboui.style.Color;
import dev.tamboui.toolkit.Toolkit;
import dev.tamboui.toolkit.app.ToolkitRunner;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.widgets.input.TextInputState;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.theme.EmbabelSmithTheme;

import org.springframework.stereotype.Component;

@Component
record TuiSurface(AgentSpecRunService runService, EmbabelSmithProperties settings, EmbabelSmithTheme theme) {

	// The banner copy is this surface's own: the shared theme carries no default.
	private static final String BANNER_TITLE = "Embabel Smith";

	void run() throws Exception {
		var sourceUri = this.settings.sourceOr("");
		var tier = parseTrustTier(this.settings.trustTierOr("HIGH"));
		var goals = new TuiGoalListing().list(sourceUri, tier);
		try (var executor = new TuiRunExecutor(this.runService)) {
			var session = new TuiSession(sourceUri, tier, goals, executor);
			var input = new TextInputState();
			var savedErr = System.err;
			System.setErr(errLog());
			try {
				var runner = ToolkitRunner.builder().build();
				runner.setWindowTitle(this.theme.bannerTitleOr(BANNER_TITLE));
				runner.eventRouter().addGlobalHandler(new TuiKeyHandler(session, input, runner::quit));
				// pollRun first: only the render thread moves the session, so the frame
				// shows the completion.
				runner.run(() -> {
					session.pollRun();
					return render(session, input, this.theme);
				});
			}
			finally {
				System.setErr(savedErr);
			}
		}
	}

	// Package-private: the render test draws the same element tree into a buffer.
	static Element render(TuiSession session, TextInputState input, EmbabelSmithTheme theme) {
		// A borderless filled panel paints the page colour over the whole frame, so the
		// theme never leans on the terminal's own background.
		var children = new ArrayList<Element>();
		children.add(header(session, theme));
		children.add(transcript(session, theme));
		if (input.text().startsWith("/")) {
			children.add(slashMenu(session, input.text().substring(1), theme));
		}
		children.add(composer(session, input, theme));
		children.add(footer(session, theme));
		return Toolkit.panel(Toolkit.column(children.toArray(Element[]::new)))
			.borderless()
			.fill()
			.bg(Color.hex(theme.page()));
	}

	private static Element header(TuiSession session, EmbabelSmithTheme theme) {
		var goal = (session.activeGoal() == null) ? "no goal — type / to pick" : session.activeGoal().name();
		return Toolkit.row(Toolkit.text(theme.bannerTitleOr(BANNER_TITLE)).bold().fg(Color.hex(theme.primary())),
				Toolkit.text("· goal: " + goal).fg(muted(theme)));
	}

	// The transcript scrolls over whole blocks — a turn's heading and each of its fields.
	// A new turn pins itself into view at the top of the area; the offset lives in the
	// session because the element tree is rebuilt every frame.
	private static Element transcript(TuiSession session, EmbabelSmithTheme theme) {
		var blocks = new ArrayList<Element>();
		for (var turn : session.transcript()) {
			blocks.addAll(turnBlocks(session, turn, theme));
		}
		if (blocks.isEmpty()) {
			return Toolkit.text("The conversation starts here — type / to pick a goal, then write.")
				.fg(muted(theme))
				.constraint(Constraint.fill());
		}
		var scrollable = Toolkit.scrollable(blocks.toArray(Element[]::new));
		scrollable.state().contentLength(blocks.size()).position(session.transcriptScroll());
		return scrollable.constraint(Constraint.fill());
	}

	private static List<Element> turnBlocks(TuiSession session, TuiSession.SessionTurn turn, EmbabelSmithTheme theme) {
		var blocks = new ArrayList<Element>();
		if (turn.user()) {
			blocks.add(Toolkit.column(Toolkit.text("you · " + turn.goalName()).bold().fg(Color.hex(theme.accent())),
					Toolkit.text(turn.input()).fg(ink(theme))));
			return blocks;
		}
		if (turn.pending()) {
			blocks.add(Toolkit.text("smith · running " + turn.goalName() + "…").fg(Color.hex(theme.primary())));
			return blocks;
		}
		var result = turn.result();
		var heading = new ArrayList<Element>();
		heading.add(Toolkit.text(turn.goalName() + (result.success() ? " — succeeded" : " — failed"))
			.bold()
			.fg(Color.hex((result.success()) ? theme.success() : theme.failure())));
		result.notes().forEach((note) -> heading.add(Toolkit.text("note: " + note).fg(muted(theme))));
		var fields = ResponseRenderer.fields(result, turn.expanded(), session.focusedCollapsible(), theme);
		if (fields.isEmpty()) {
			heading.add(Toolkit.text((result.success()) ? result.output() : result.error()).fg(ink(theme)));
			heading.add(traceLine(result, theme));
			blocks.add(Toolkit.column(heading.toArray(Element[]::new)));
			return blocks;
		}
		blocks.add(Toolkit.column(heading.toArray(Element[]::new)));
		blocks.addAll(fields);
		blocks.add(traceLine(result, theme));
		return blocks;
	}

	private static Element traceLine(AgentSpecRunService.RunResult result, EmbabelSmithTheme theme) {
		return Toolkit.text((result.trace() != null) ? "Trace recorded in the shared store" : "No trace recorded")
			.fg(muted(theme));
	}

	// The slash menu reads the goal names under the fragment and offers them as the
	// list's
	// entries; the session's selection highlights one.
	private static Element slashMenu(TuiSession session, String fragment, EmbabelSmithTheme theme) {
		var matches = session.slashMatches(fragment);
		if (matches.isEmpty()) {
			return Toolkit.text("no goal matches /" + fragment).fg(muted(theme));
		}
		var names = matches.stream().map(TuiGoalListing.RunnableGoal::name).toList();
		return Toolkit.list(names)
			.selected(session.slashSelection())
			.rounded()
			.borderColor(Color.hex(theme.border()))
			.fg(ink(theme))
			.highlightColor(Color.hex(theme.primary()))
			.bg(Color.hex(theme.surface()))
			.fill();
	}

	private static Element composer(TuiSession session, TextInputState input, EmbabelSmithTheme theme) {
		var placeholder = (session.activeGoal() == null) ? "Write to the runtime…  (/ picks a goal)"
				: "Write to " + session.activeGoal().name() + "…";
		return Toolkit.textInput(input).placeholder(placeholder).rounded().borderColor(Color.hex(theme.border()));
	}

	private static Element footer(TuiSession session, EmbabelSmithTheme theme) {
		var lines = new ArrayList<Element>();
		if (session.formError() != null) {
			lines.add(Toolkit.text(session.formError()).fg(Color.hex(theme.failure())));
		}
		lines
			.add(Toolkit.text("/ goal · Enter run · ↑↓ scroll · Tab field · ^E expand · Ctrl+C quit").fg(muted(theme)));
		return Toolkit.column(lines.toArray(Element[]::new));
	}

	private static Color ink(EmbabelSmithTheme theme) {
		return Color.hex(theme.ink());
	}

	private static Color muted(EmbabelSmithTheme theme) {
		return Color.hex(theme.inkMuted());
	}

	// The engine announces posture on System.err; a second console writer would corrupt
	// the screen.
	private static PrintStream errLog() throws Exception {
		var path = Path.of(System.getProperty("user.home"), ".embabel-smith", "logs", "embabel-smith-tui.err.log");
		Files.createDirectories(path.getParent());
		return new PrintStream(Files.newOutputStream(path, StandardOpenOption.CREATE, StandardOpenOption.APPEND), true);
	}

	static TrustTier parseTrustTier(String value) {
		try {
			return TrustTier.valueOf(value.toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("Unknown trust tier '" + value + "'; expected STANDARD or HIGH", ex);
		}
	}

}
