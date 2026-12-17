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

	private static final String BANNER_TAGLINE = "the agent-spec engine, from the terminal";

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
		Element screen = switch (session.screen()) {
			case GOALS -> renderGoals(session, theme);
			case INPUT -> renderInput(session, input, theme);
			case RUN -> renderRun(session, theme);
			case HISTORY -> renderHistory(session, theme);
		};
		return Toolkit.panel(screen).borderless().fill().bg(Color.hex(theme.page()));
	}

	private static Element renderGoals(TuiSession session, EmbabelSmithTheme theme) {
		var banner = banner(theme);
		if (session.goals().isEmpty()) {
			return Toolkit.column(banner,
					labelledPanel(theme, "Goals", Toolkit.text("No goals exported by " + session.sourceUri())),
					Toolkit.text("q quit").fg(muted(theme)));
		}
		var names = session.goals().stream().map(TuiGoalListing.RunnableGoal::name).toList();
		return Toolkit.column(banner, labelledList(names, "Goals — " + session.sourceUri(), session.goalIndex(), theme),
				Toolkit.text("up/down select · Enter open · q quit").fg(muted(theme)));
	}

	private static Element renderInput(TuiSession session, TextInputState input, EmbabelSmithTheme theme) {
		var goal = session.activeGoal();
		var lines = new ArrayList<Element>();
		lines.add(Toolkit.text("Goal: " + goal.name()).bold().fg(ink(theme)));
		lines.add(Toolkit.text((goal.requiresInput()) ? "Type the input this goal needs:"
				: "This goal takes no input — Enter runs it as is.")
			.fg(muted(theme)));
		lines.add((input.text().isEmpty()) ? Toolkit.text("(waiting for input)").fg(muted(theme))
				: Toolkit.text(input.text()).fg(ink(theme)));
		if (session.formError() != null) {
			lines.add(Toolkit.text(session.formError()).fg(Color.hex(theme.failure())));
		}
		return Toolkit.column(labelledPanel(theme, "Input", lines.toArray(Element[]::new)),
				Toolkit.text("Enter run · Esc back · Ctrl+C quit").fg(muted(theme)));
	}

	private static Element renderRun(TuiSession session, EmbabelSmithTheme theme) {
		if (session.isRunning()) {
			return Toolkit.column(
					labelledPanel(theme, "Run",
							Toolkit.row(Toolkit.spinner().fg(Color.hex(theme.primary())),
									Toolkit.text("Running " + session.activeGoal().name() + "…").fg(ink(theme)))),
					Toolkit.text("The engine reports no per-step progress — the result shows when the run completes.")
						.fg(muted(theme)),
					Toolkit.text("Ctrl+C quit").fg(muted(theme)));
		}
		var run = session.viewed();
		var result = run.result();
		var lines = new ArrayList<Element>();
		lines.add(Toolkit.text(run.goalName() + (result.success() ? " — succeeded" : " — failed"))
			.bold()
			.fg(Color.hex((result.success()) ? theme.success() : theme.failure())));
		result.notes().forEach((note) -> lines.add(Toolkit.text("note: " + note).fg(muted(theme))));
		var response = ResponseRenderer.render(result, session.expandedFields(), session.collapsibleSelection(),
				session.responseScroll(), theme);
		if (response != null) {
			lines.add(response);
		}
		else {
			lines.add(Toolkit.text((result.success()) ? result.output() : result.error()).fg(ink(theme)));
		}
		lines.add(Toolkit.text((result.trace() != null) ? "Trace recorded in the shared store" : "No trace recorded")
			.fg(muted(theme)));
		return Toolkit.column(labelledPanel(theme, "Run", lines.toArray(Element[]::new)),
				Toolkit.text(hint(result)).fg(muted(theme)));
	}

	// The response area scrolls over whole fields; the hint names the keys that move it.
	private static String hint(AgentSpecRunService.RunResult result) {
		if (ResponseRenderer.responseFields(result).isEmpty()) {
			return "Enter/Esc back · h history · q quit";
		}
		return (ResponseRenderer.collapsibleFields(result).isEmpty())
				? "Enter/Esc back · ↑↓ scroll · h history · q quit"
				: "Enter/Esc back · ↑↓ select · Space expand · PgUp/PgDn · h history · q quit";
	}

	private static Element renderHistory(TuiSession session, EmbabelSmithTheme theme) {
		var entries = session.history()
			.stream()
			.map((run) -> run.goalName() + " — " + (run.result().success() ? "succeeded" : "failed"))
			.toList();
		return Toolkit.column(labelledList(entries, "Session history", session.historyIndex(), theme),
				Toolkit.text("up/down select · Enter view · Esc back · q quit").fg(muted(theme)));
	}

	private static Element banner(EmbabelSmithTheme theme) {
		return Toolkit
			.panel(Toolkit.text(theme.bannerTitleOr(BANNER_TITLE)).bold().fg(Color.hex(theme.primary())).centered(),
					Toolkit.text(theme.bannerTaglineOr(BANNER_TAGLINE)).fg(muted(theme)).centered())
			.rounded()
			.borderColor(Color.hex(theme.accent()))
			.bg(Color.hex(theme.surface()))
			.fill();
	}

	// The panel and the list widgets both render their titles in the border colour,
	// which vanishes on the themed surfaces, so the label sits above the box as the
	// studio's eyebrows do.
	private static Element labelledPanel(EmbabelSmithTheme theme, String label, Element... children) {
		return Toolkit.column(Toolkit.text(label).fg(ink(theme)),
				Toolkit.panel(children)
					.rounded()
					.borderColor(Color.hex(theme.border()))
					.bg(Color.hex(theme.surface()))
					.fill());
	}

	private static Element labelledList(List<String> entries, String label, int selected, EmbabelSmithTheme theme) {
		return Toolkit.column(Toolkit.text(label).fg(ink(theme)),
				Toolkit.list(entries)
					.selected(selected)
					.rounded()
					.borderColor(Color.hex(theme.border()))
					.fg(ink(theme))
					.highlightColor(Color.hex(theme.primary()))
					.bg(Color.hex(theme.surface()))
					.fill());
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
