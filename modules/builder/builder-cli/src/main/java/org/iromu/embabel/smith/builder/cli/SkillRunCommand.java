/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.cli;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.iromu.embabel.smith.builder.core.AiSpecPromptCaller;
import org.iromu.embabel.smith.builder.core.ReferenceAwarePromptCaller;
import org.iromu.embabel.smith.builder.skill.PublishedSkillHost;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

@Command(name = "skill-run", description = "Answer a request with a published skill folder's tools attached")
public class SkillRunCommand implements Callable<Integer> {

	@Option(names = "--skill-dir", required = true, description = "Published skill directory to load — the "
			+ "directory a build published into, holding one folder per skill (not a single skill's folder)")
	Path skillDir;

	@Parameters(index = "0", paramLabel = "REQUEST", arity = "1", description = "The request to answer")
	String request;

	private final Ai ai;

	/**
	 * Null on a run where nothing offered an engine; the skill's scripts stay uncallable.
	 */
	private final SkillScriptExecutionEngine scriptEngine;

	public SkillRunCommand(Ai ai, SkillScriptExecutionEngine scriptEngine) {
		this.ai = ai;
		this.scriptEngine = scriptEngine;
	}

	@Override
	public Integer call() {
		if (!Files.isDirectory(this.skillDir)) {
			System.err.println("No published skill directory at " + this.skillDir
					+ " — a --target skill build writes one under its --out, and nothing here publishes it.");
			return 1;
		}
		PublishedSkillHost host = new PublishedSkillHost(this.skillDir, this.scriptEngine);
		PublishedSkillHost.Loading loading = host.loading();
		System.out
			.println("skills loaded: " + (loading.loaded().isEmpty() ? "(none)" : String.join(", ", loading.loaded())));
		for (PublishedSkillHost.Dropped dropped : loading.dropped()) {
			System.out.println("skipped: " + dropped.folder() + " — " + dropped.reason());
		}
		if (loading.isEmpty()) {
			System.err.println("Nothing loaded from " + this.skillDir
					+ ", so this run offers no skill. The folders above say why each was refused.");
			return 1;
		}
		try {
			System.out.println(caller().call("", this.request, host.skills()));
			return 0;
		}
		catch (Exception ex) {
			System.err.println((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
			return 1;
		}
	}

	protected ReferenceAwarePromptCaller caller() {
		return new AiSpecPromptCaller(this.ai);
	}

}
