/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.hubspot.jinjava.Jinjava;
import com.hubspot.jinjava.JinjavaConfig;

/**
 * Loads and renders the bundled jinja prompt templates: the template file is the single
 * source of truth for a prompt, and code supplies only the variables.
 *
 * @author Ivan Rodriguez
 */
public final class PromptTemplates {

	// An unknown token must fail the render rather than empty the slot silently: a prompt
	// with a missing instruction reads as a plausible but worse completion, not an error.
	private static final Jinjava JINJA = new Jinjava(JinjavaConfig.newBuilder()
		.withFailOnUnknownTokens(true)
		.withTrimBlocks(true)
		.withLstripBlocks(true)
		.withKeepTrailingNewline(true)
		.build());

	private PromptTemplates() {
	}

	/**
	 * Renders a bundled prompt template that takes no variables.
	 * @param resource the classpath location of the template, e.g.
	 * {@code /prompts/x.jinja}
	 * @return the rendered prompt text
	 */
	public static String render(String resource) {
		return render(resource, Map.of());
	}

	/**
	 * Renders a bundled prompt template.
	 * @param resource the classpath location of the template
	 * @param context the template variables
	 * @return the rendered prompt text
	 */
	public static String render(String resource, Map<String, ?> context) {
		return JINJA.render(load(resource), context);
	}

	private static String load(String resource) {
		try (InputStream in = PromptTemplates.class.getResourceAsStream(resource)) {
			if (in == null) {
				throw new IllegalStateException("prompt resource not found: " + resource);
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to load prompt " + resource + ": " + ex.getMessage(), ex);
		}
	}

}
