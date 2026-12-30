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
import org.iromu.embabel.smith.builder.core.BuilderAgentSpecPaths;
import org.iromu.embabel.smith.builder.core.CompiledDraft;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class SpecDrivenAgentSpecGenerator implements AgentSpecGenerator {

	public static Path builderSpec() {
		return BuilderAgentSpecPaths.directory("builder-spec-one-shot");
	}

	private final InvokerFactory invokers;

	private final Path specDir;

	private final AgentSpecReader reader = new AgentSpecReader();

	private final ObjectMapper json = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	public SpecDrivenAgentSpecGenerator(InvokerFactory invokers, Path specDir) {
		this.invokers = invokers;
		this.specDir = specDir;
	}

	@Override
	public CompiledDraft generate(String description) {
		return generate(description, null);
	}

	@Override
	public CompiledDraft generate(String description, String model) {
		AgentSpec spec = readSpec();
		String answer = this.invokers.invokerFor(spec, model).invoke(description);
		if (answer == null || answer.isBlank()) {
			throw new IllegalStateException("spec flow: the goal '" + goalName(spec) + "' of the spec '" + spec.name()
					+ "' produced no output, so there is no draft to parse (the Java flow is not attempted)");
		}
		AgentSpec drafted = parse(answer);
		return new CompiledDraft(drafted.name(), drafted, List.of());
	}

	private AgentSpec readSpec() {
		try {
			return this.reader.read(this.specDir);
		}
		catch (IOException | RuntimeException ex) {
			throw new IllegalStateException(
					"spec flow: failed to load the builder spec at " + this.specDir + ": " + ex.getMessage(), ex);
		}
	}

	private AgentSpec parse(String answer) {
		AgentSpec drafted;
		try {
			drafted = this.json.readValue(AgentSpecNormalizer.extractJson(answer), AgentSpec.class);
		}
		catch (Exception ex) {
			throw new IllegalStateException("spec flow: the spec's goal did not return valid agent spec JSON: "
					+ ex.getMessage() + "; it returned " + abbreviate(answer), ex);
		}
		return AgentSpecNormalizer.normalize(drafted);
	}

	private static String goalName(AgentSpec spec) {
		return (spec.goal() != null) ? spec.goal().name() : "(no goal)";
	}

	private static String abbreviate(String answer) {
		return (answer.length() <= 200) ? answer : answer.substring(0, 200) + "...";
	}

}
