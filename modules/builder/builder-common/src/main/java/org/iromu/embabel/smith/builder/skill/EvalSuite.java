/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import java.util.List;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

public record EvalSuite(String skillName, List<Eval> evals) {

	private static final ObjectMapper JSON = JsonMapper.builder()
		.propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	public EvalSuite {
		evals = (evals != null) ? List.copyOf(evals) : List.of();
	}

	/**
	 * Parses an {@code evals.json} document.
	 * @param json the raw evals.json content.
	 * @return the parsed suite.
	 */
	public static EvalSuite parse(String json) {
		try {
			return JSON.readValue(json, EvalSuite.class);
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to parse evals.json: " + ex.getMessage(), ex);
		}
	}

	/**
	 * Renders the suite as the {@code evals.json} document that is published beside the
	 * skill — the inverse of {@link #parse}.
	 * @return the evals.json content.
	 */
	public String toJson() {
		try {
			return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(this);
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to render evals.json: " + ex.getMessage(), ex);
		}
	}

	/**
	 * A single scenario eval.
	 *
	 * @param id the unique integer identifier.
	 * @param prompt the scenario task to execute.
	 * @param expectedOutput a human-readable description of a correct result.
	 * @param files optional input file paths (relative to the skill root).
	 * @param expectations verifiable statements a correct answer must satisfy.
	 */
	public record Eval(int id, String prompt, String expectedOutput, List<String> files, List<String> expectations) {

		public Eval {
			files = (files != null) ? List.copyOf(files) : List.of();
			expectations = (expectations != null) ? List.copyOf(expectations) : List.of();
		}

	}

}
