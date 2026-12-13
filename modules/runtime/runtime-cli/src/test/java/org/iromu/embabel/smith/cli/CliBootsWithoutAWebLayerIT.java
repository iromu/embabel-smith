/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.cli;

import java.util.List;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.shell.core.command.CommandParser;
import org.springframework.shell.core.command.CommandRegistry;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The second test is the control the first one's absence needs: a live context, so the
 * missing web server is real.
 */
// The default runner reads stdin until EOF, which never arrives in a forked test JVM.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
		properties = { "spring.shell.interactive.enabled=false" })
class CliBootsWithoutAWebLayerIT {

	@Autowired
	private ApplicationContext context;

	@Test
	void theContextHoldsNoWebServer() {
		assertThat(this.context).isNotInstanceOf(WebApplicationContext.class);
	}

	@Test
	void theShellHoldsTheModuleSCommandsAndTheRunService() {
		var registry = this.context.getBean(CommandRegistry.class);
		assertThat(registry.getCommandByName("run")).isNotNull();
		assertThat(registry.getCommandByName("goals")).isNotNull();

		// The run command's option surface is part of its contract: the source and the
		// tier
		// override the deployment's configuration, the goal, input and planner travel to
		// the
		// run service.
		var runCommand = registry.getCommandByName("run");
		List<String> options = runCommand.getOptions().stream().map(option -> option.longName()).toList();
		assertThat(options).containsExactlyInAnyOrder("source", "goal", "input", "planner", "trustTier");

		assertThat(this.context.getBean(AgentSpecRunService.class)).isNotNull();
	}

	@Test
	void theParserRoutesUnmatchedTextToTheIntentCommand() {
		var parser = this.context.getBean(CommandParser.class);
		assertThat(parser).isInstanceOf(IntentRoutingCommandParser.class);
		assertThat(parser.parse("17 plus 25").commandName()).isEqualTo(IntentCommand.NAME);
		assertThat(parser.parse("help me").commandName()).isEqualTo("help");

		// getCommandByName is the lookup the executor dispatches with, and it excludes
		// hidden commands — so a non-null result proves the rewritten line is reachable.
		var intent = this.context.getBean(CommandRegistry.class).getCommandByName(IntentCommand.NAME);
		assertThat(intent).isNotNull();
	}

}
