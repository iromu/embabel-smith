/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.cli;

import java.util.ArrayList;
import java.util.Locale;

import com.embabel.agent.api.common.autonomy.Autonomy;
import com.embabel.agent.api.common.autonomy.GoalChoiceApprover;
import com.embabel.agent.api.common.autonomy.GoalNotApproved;
import com.embabel.agent.api.common.autonomy.GoalSelectionOptions;
import com.embabel.agent.api.common.autonomy.NoGoalFound;
import com.embabel.agent.api.common.ranking.Ranking;
import com.embabel.agent.api.common.ranking.Rankings;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.Goal;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.shell.core.command.Command;
import org.springframework.shell.core.command.CommandContext;
import org.springframework.shell.core.command.ExitStatus;
import org.springframework.stereotype.Component;

// Spring Shell excludes hidden commands from the executor's lookup, so the rewrite target must stay visible.
@Component
public class IntentCommand implements Command {

	/**
	 * The reserved token the parser rewrites unmatched text under.
	 */
	public static final String NAME = "__intent__";

	// The bar a ranking must clear to be run without being asked twice: below it the
	// command prints the rankings and names the explicit run instead of guessing.
	private static final double ROUTING_CUTOFF = 0.9;

	private final AgentSpecRunService runService;

	private final Autonomy autonomy;

	private final String sourceUri;

	private final TrustTier tier;

	public IntentCommand(AgentSpecRunService runService, Autonomy autonomy,
			@Value("${embabel-smith.cli.source:folder:../../../agent-specs}") String sourceUri,
			@Value("${embabel-smith.cli.trust-tier:HIGH}") String configuredTier) {
		this.runService = runService;
		this.autonomy = autonomy;
		this.sourceUri = sourceUri;
		this.tier = EmbabelSmithCliCommands.parseTier(configuredTier);
	}

	/**
	 * The reserved token this command answers to.
	 * @return the token the parser routes unmatched text under
	 */
	@Override
	public String getName() {
		return NAME;
	}

	/**
	 * What the command does, for anything that surfaces it.
	 * @return the description
	 */
	@Override
	public String getDescription() {
		return "Route typed text to the goal that fits it";
	}

	@Override
	public ExitStatus execute(CommandContext context) throws Exception {
		var arguments = context.parsedInput().arguments();
		var raw = String.join(" ", arguments.stream().map((argument) -> argument.value()).toList());
		if (raw.isBlank()) {
			write(context, """
					Type a question or a task and the shell routes it to the goal that fits \
					— or name one: run --goal <name> --input '<text>'""");
			return ExitStatus.OK;
		}
		String goalName;
		double score;
		try {
			Agent scope = this.runService.ingest(this.sourceUri);
			var seeker = this.autonomy.createGoalSeeker(raw,
					GoalChoiceApprover.Companion.approveWithScoreOver(ROUTING_CUTOFF), scope,
					new GoalSelectionOptions(null, null, false));
			var top = seeker.getRankings().rankings().getFirst();
			goalName = top.getMatch().getName();
			score = top.getScore();
		}
		catch (Exception ex) {
			// The platform's Kotlin side throws the approval failures past the
			// signature — checked in Java terms, undeclared in bytecode terms — so
			// they arrive here as Exception and are sorted by type; anything else
			// is a real failure and travels on.
			var rankings = switch (ex) {
				case GoalNotApproved approved -> approved.getGoalRankings();
				case NoGoalFound found -> found.getGoalRankings();
				default -> null;
			};
			if (rankings == null) {
				throw ex;
			}
			write(context, notRouted(raw, rankings));
			return ExitStatus.OK;
		}
		var routed = "→ " + goalName + " (" + String.format(Locale.ROOT, "%.2f", score) + ")\n\n";
		var result = this.runService.run(this.sourceUri, goalName, raw, null, this.tier);
		if (!result.success()) {
			write(context, routed + result.error());
			return ExitStatus.OK;
		}
		var notes = String.join("\n", result.notes());
		write(context, routed + (notes.isEmpty() ? result.output() : notes + "\n\n" + result.output()));
		return ExitStatus.OK;
	}

	private static String notRouted(String raw, Rankings<Goal> rankings) {
		var lines = new ArrayList<String>();
		lines.add("No goal clears the " + ROUTING_CUTOFF + " routing bar for \"" + raw + "\".");
		for (Ranking<Goal> ranking : rankings.rankings()) {
			lines
				.add("  " + ranking.getMatch().getName() + ": " + String.format(Locale.ROOT, "%.2f", ranking.getScore())
						+ " - " + ranking.getMatch().getDescription());
		}
		lines.add("Run one explicitly: run --goal <name> --input '<text>'");
		return String.join("\n", lines);
	}

	private static void write(CommandContext context, String text) {
		context.outputWriter().println(text);
		context.outputWriter().flush();
	}

}
