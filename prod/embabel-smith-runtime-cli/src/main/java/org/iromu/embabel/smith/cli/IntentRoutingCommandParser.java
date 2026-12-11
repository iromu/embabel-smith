/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.cli;

import java.util.List;

import org.springframework.shell.core.command.CommandArgument;
import org.springframework.shell.core.command.CommandParser;
import org.springframework.shell.core.command.CommandRegistry;
import org.springframework.shell.core.command.DefaultCommandParser;
import org.springframework.shell.core.command.ParsedInput;
import org.springframework.stereotype.Component;

// The rewrite uses the executor's own lookup, so a name passed through is one the executor will find.
@Component
public class IntentRoutingCommandParser implements CommandParser {

	private final CommandRegistry registry;

	private final DefaultCommandParser delegate;

	public IntentRoutingCommandParser(CommandRegistry registry) {
		this.registry = registry;
		this.delegate = new DefaultCommandParser(registry);
	}

	@Override
	public ParsedInput parse(String line) {
		ParsedInput parsed;
		try {
			parsed = this.delegate.parse(line);
		}
		catch (RuntimeException ex) {
			return intentFor(line);
		}
		var commandName = parsed.commandName();
		if ((commandName != null) && !commandName.isBlank() && (this.registry.getCommandByName(commandName) != null)) {
			return parsed;
		}
		return intentFor(line);
	}

	private static ParsedInput intentFor(String line) {
		return new ParsedInput(IntentCommand.NAME, List.of(), List.of(),
				List.of(new CommandArgument(0, null, null, line, String.class)));
	}

}
