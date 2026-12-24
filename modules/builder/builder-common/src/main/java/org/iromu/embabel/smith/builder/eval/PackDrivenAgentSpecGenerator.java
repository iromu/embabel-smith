/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.iromu.embabel.smith.builder.core.AgentSpecGenerator;
import org.iromu.embabel.smith.builder.core.AgentSpecNormalizer;
import org.iromu.embabel.smith.builder.core.BuilderPackPaths;
import org.iromu.embabel.smith.builder.core.CompiledDraft;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class PackDrivenAgentSpecGenerator implements AgentSpecGenerator {

	public static Path builderPack() {
		return BuilderPackPaths.directory("builder-spec-one-shot");
	}

	private final InvokerFactory invokers;

	private final Path packDir;

	private final AgentSpecReader reader = new AgentSpecReader();

	private final ObjectMapper json = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	public PackDrivenAgentSpecGenerator(InvokerFactory invokers, Path packDir) {
		this.invokers = invokers;
		this.packDir = packDir;
	}

	@Override
	public CompiledDraft generate(String description) {
		return generate(description, null);
	}

	@Override
	public CompiledDraft generate(String description, String model) {
		AgentSpec pack = readPack();
		String answer = this.invokers.invokerFor(pack, model).invoke(description);
		if (answer == null || answer.isBlank()) {
			throw new IllegalStateException("pack flow: the goal '" + goalName(pack) + "' of the pack '" + pack.name()
					+ "' produced no output, so there is no draft to parse (the Java flow is not attempted)");
		}
		AgentSpec drafted = parse(answer);
		return new CompiledDraft(drafted.name(), drafted, List.of());
	}

	private AgentSpec readPack() {
		try {
			return this.reader.read(this.packDir);
		}
		catch (IOException | RuntimeException ex) {
			throw new IllegalStateException(
					"pack flow: failed to load the builder pack at " + this.packDir + ": " + ex.getMessage(), ex);
		}
	}

	private AgentSpec parse(String answer) {
		AgentSpec drafted;
		try {
			drafted = this.json.readValue(AgentSpecNormalizer.extractJson(answer), AgentSpec.class);
		}
		catch (Exception ex) {
			throw new IllegalStateException("pack flow: the pack's goal did not return valid agent spec JSON: "
					+ ex.getMessage() + "; it returned " + abbreviate(answer), ex);
		}
		return AgentSpecNormalizer.normalize(drafted);
	}

	private static String goalName(AgentSpec pack) {
		return (pack.goal() != null) ? pack.goal().name() : "(no goal)";
	}

	private static String abbreviate(String answer) {
		return (answer.length() <= 200) ? answer : answer.substring(0, 200) + "...";
	}

}
