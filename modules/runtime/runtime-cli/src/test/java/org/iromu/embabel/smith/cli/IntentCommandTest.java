/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.cli;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.embabel.agent.api.common.autonomy.Autonomy;
import com.embabel.agent.api.common.autonomy.GoalNotApproved;
import com.embabel.agent.api.common.ranking.Ranking;
import com.embabel.agent.api.common.ranking.Rankings;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.Goal;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.junit.jupiter.api.Test;

import org.springframework.shell.core.command.CommandArgument;
import org.springframework.shell.core.command.CommandContext;
import org.springframework.shell.core.command.ParsedInput;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IntentCommandTest {

	private static final String SOURCE = "folder:configured-source";

	private final AtomicReference<RunCall> captured = new AtomicReference<>();

	@Test
	void theTopRankedGoalRunsAgainstTheTypedText() throws Exception {
		var output = executeAgainst(
				command(autonomyOver(List.of(new Ranking<>(goal("arithmeticAnswered", "worked out"), 0.95)))),
				"17 plus 25");

		assertThat(output).contains("arithmeticAnswered (0.95)").contains("42");
		assertThat(this.captured.get())
			.isEqualTo(new RunCall(SOURCE, "arithmeticAnswered", "17 plus 25", null, TrustTier.HIGH));
	}

	@Test
	void aRankingBelowTheBarPrintsTheRankingsInsteadOfRunning() throws Exception {
		var autonomy = mock(Autonomy.class);
		var rankings = new Rankings<>(List.of(new Ranking<>(goal("domainAnswer", "coffee"), 0.40)));
		// The approval failures are checked exceptions the platform's Kotlin side throws
		// past its own signature, so the stub answers by throwing — thenThrow would
		// reject an exception the method declares none of.
		when(autonomy.createGoalSeeker(anyString(), any(), any(), any())).thenAnswer(invocation -> {
			// The platform's Kotlin constructor rejects a null platform, so the stub
			// carries a mock one — the command never reads it off the exception.
			throw new GoalNotApproved(invocation.getArgument(0), rankings, "below the bar", mock(AgentPlatform.class));
		});

		var output = executeAgainst(command(autonomy), "what is the capital of france");

		assertThat(output).contains("No goal clears").contains("domainAnswer: 0.40").contains("run --goal");
		assertThat(this.captured.get()).isNull();
	}

	@Test
	void anEmptyLineAsksForText() throws Exception {
		var output = executeAgainst(command(mock(Autonomy.class)), "");

		assertThat(output).contains("Type a question");
	}

	private IntentCommand command(Autonomy autonomy) {
		return new IntentCommand(stubRunService(), autonomy,
				new EmbabelSmithProperties(List.of(SOURCE), "HIGH", null, null, null));
	}

	private static Autonomy autonomyOver(List<Ranking<Goal>> rankings) {
		var autonomy = mock(Autonomy.class);
		var seeker = new Autonomy.GoalSeeker(mock(Agent.class), new Rankings<>(rankings));
		when(autonomy.createGoalSeeker(anyString(), any(), any(), any())).thenReturn(seeker);
		return autonomy;
	}

	private static Goal goal(String name, String description) {
		var goal = mock(Goal.class);
		when(goal.getName()).thenReturn(name);
		when(goal.getDescription()).thenReturn(description);
		return goal;
	}

	private AgentSpecRunService stubRunService() {
		return new AgentSpecRunService(null) {
			@Override
			public Agent ingest(String sourceUri) {
				return mock(Agent.class);
			}

			@Override
			public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier) {
				IntentCommandTest.this.captured.set(new RunCall(sourceUri, goal, input, plannerOverride, tier));
				return new RunResult(true, "42", null, null, List.of(), null);
			}
		};
	}

	private static String executeAgainst(IntentCommand command, String raw) throws Exception {
		var writer = new StringWriter();
		var parsed = new ParsedInput(IntentCommand.NAME, List.of(), List.of(),
				List.of(new CommandArgument(0, null, null, raw, String.class)));
		command.execute(new CommandContext(parsed, null, new PrintWriter(writer), null));
		return writer.toString();
	}

	private record RunCall(String sourceUri, String goal, String input, String planner, TrustTier tier) {
	}

}
