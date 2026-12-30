/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.iromu.embabel.smith.builder.cli.BlueprintCommand;
import org.iromu.embabel.smith.builder.cli.BuildCommand;
import org.iromu.embabel.smith.builder.cli.EmbabelSmithBuilderCommand;
import org.iromu.embabel.smith.builder.cli.SkillRunCommand;
import org.iromu.embabel.smith.builder.cli.SpecDiagramCommand;
import org.iromu.embabel.smith.builder.core.BuilderAgent;
import org.iromu.embabel.smith.builder.tools.ToolSurface;
import picocli.CommandLine;

import org.springframework.beans.factory.BeanFactory;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

// BuilderAgent is excluded from component scanning: it is always constructed manually, with an explicit scratch dir and compiler.
@SpringBootApplication
@ComponentScan(basePackages = "org.iromu.embabel.smith.builder",
		excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = BuilderAgent.class))
public class EmbabelSmithBuilderApplication {

	public static void main(String[] args) {
		ConfigurableApplicationContext context = new SpringApplicationBuilder(EmbabelSmithBuilderApplication.class)
			.web(WebApplicationType.NONE)
			.run(args);
		int exitCode;
		try {
			AgentPlatform platform = context.getBean(AgentPlatform.class);
			Ai ai = context.getBean(Ai.class);
			CommandLine embabelSmith = new CommandLine(new EmbabelSmithBuilderCommand());
			// The surface is the bean the tool groups were built with, so the CLI and the
			// tools see the
			// same opened roots. One engine lookup for both consumers: two could disagree
			// about what
			// embabel-smith.builder.skill-scripts.enabled decided.
			SkillScriptExecutionEngine scriptEngine = scriptEngine(context);
			embabelSmith
				.addSubcommand(new BuildCommand(platform, ai, context.getBean(ToolSurface.class), scriptEngine));
			embabelSmith.addSubcommand(new SkillRunCommand(ai, scriptEngine));
			embabelSmith.addSubcommand(new BlueprintCommand(ai));
			embabelSmith.addSubcommand(new SpecDiagramCommand());
			exitCode = embabelSmith.execute(args);
		}
		catch (Exception ex) {
			System.err.println((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
			exitCode = 1;
		}
		finally {
			context.close();
		}
		System.exit(exitCode);
	}

	// Never constructed here: a directly-built engine would make the
	// skill-scripts.enabled switch inert.
	static SkillScriptExecutionEngine scriptEngine(BeanFactory beans) {
		return beans.getBeanProvider(SkillScriptExecutionEngine.class).getIfAvailable();
	}

}
