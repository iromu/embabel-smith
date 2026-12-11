/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.cli;

import org.junit.jupiter.api.Test;

import org.springframework.shell.core.command.Command;
import org.springframework.shell.core.command.CommandContext;
import org.springframework.shell.core.command.CommandRegistry;
import org.springframework.shell.core.command.ExitStatus;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The registry carries one real command, so the pass-through is a real lookup, not a name
 * match.
 */
class IntentRoutingCommandParserTest {

	private final CommandRegistry registry = new CommandRegistry();

	private final IntentRoutingCommandParser parser = new IntentRoutingCommandParser(this.registry);

	@Test
	void aRegisteredCommandPassesThroughUntouched() {
		this.registry.registerCommand(new Named("help"));

		assertThat(this.parser.parse("help me").commandName()).isEqualTo("help");
	}

	@Test
	void anUnregisteredFirstTokenRoutesTheWholeLineAsText() {
		assertThat(this.parser.parse("17 plus 25").commandName()).isEqualTo(IntentCommand.NAME);
		assertThat(this.parser.parse("17 plus 25").arguments()).singleElement()
			.satisfies(argument -> assertThat(argument.value()).isEqualTo("17 plus 25"));
	}

	@Test
	void aLineTheDefaultParserCannotParseRoutesAsTextToo() {
		// Whatever the delegate does with the unbalanced quote — throw or hand back an
		// unregistered name — the line arrives at the intent command as typed.
		var routed = this.parser.parse("\"unclosed");

		assertThat(routed.commandName()).isEqualTo(IntentCommand.NAME);
		assertThat(routed.arguments()).singleElement()
			.satisfies(argument -> assertThat(argument.value()).isEqualTo("\"unclosed"));
	}

	private record Named(String name) implements Command {

		@Override
		public String getName() {
			return this.name;
		}

		@Override
		public ExitStatus execute(CommandContext context) {
			return ExitStatus.OK;
		}

	}

}
