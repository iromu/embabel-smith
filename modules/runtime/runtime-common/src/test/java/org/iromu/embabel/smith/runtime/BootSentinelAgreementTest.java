/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// The inert boot path has one moving part that can silently disagree: embabel.models.default-llm
// names a model, and the openai.custom provider registers the model its OPENAI_CUSTOM_MODELS
// placeholder falls back to. When the two defaults differ, a boot with no model variables
// configured registers the fallback under a name the default never points at, and the platform
// refuses to start. Every shipped application.yml holds the two defaults equal; this guard names
// any file that stops holding them.
class BootSentinelAgreementTest {

	private static final Pattern DEFAULT_LLM = Pattern
		.compile("default-llm:\\s*\\$\\{EMBABEL_MODELS_DEFAULT_LLM:([^}]*)}");

	private static final Pattern CUSTOM_MODELS = Pattern.compile("models:\\s*\\$\\{OPENAI_CUSTOM_MODELS:([^}]*)}");

	@Test
	void everyShippedBootYmlNamesTheSameInertModelForTheDefaultAndTheCustomProvider() throws IOException {
		Path modules = Path.of("..", "..", "..", "modules");
		assertThat(Files.isDirectory(modules)).as("the module tree sits three levels above the module directory")
			.isTrue();

		var shipped = shippedBootYmls(modules);
		assertThat(shipped).as("the guard walked the shipped boot ymls").isNotEmpty();

		var disagreements = new TreeMap<Path, String>();
		for (Path yml : shipped) {
			var text = Files.readString(yml);
			var defaultLlm = firstGroup(DEFAULT_LLM, text);
			var customModels = firstGroup(CUSTOM_MODELS, text);
			if (defaultLlm != null && !defaultLlm.equals(customModels)) {
				disagreements.put(yml, "default-llm falls back to '" + defaultLlm + "', the custom provider registers '"
						+ customModels + "'");
			}
		}
		assertThat(disagreements).as("the default-llm fallback is the model the inert custom provider registers")
			.isEmpty();
	}

	private static TreeSet<Path> shippedBootYmls(Path modules) throws IOException {
		var names = new TreeSet<Path>();
		try (Stream<Path> walk = Files.walk(modules)) {
			walk.filter(Files::isRegularFile)
				.filter(file -> file.getFileName().toString().equals("application.yml"))
				.filter(file -> !file.toString().contains("/target/"))
				.forEach(names::add);
		}
		return names;
	}

	private static String firstGroup(Pattern pattern, String text) {
		var matcher = pattern.matcher(text);
		return matcher.find() ? matcher.group(1) : null;
	}

}
