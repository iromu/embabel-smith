/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.blueprint;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.iromu.embabel.smith.builder.core.PromptData;
import org.iromu.embabel.smith.builder.core.SpecPromptCaller;

public class ProcessExtractor {

	/** Classpath location of the bundled discovery prompt. */
	private static final String PROMPT_RESOURCE = "/prompts/business_process_discovery.jinja";

	private final SpecPromptCaller caller;

	private final String template;

	public ProcessExtractor(SpecPromptCaller caller) {
		this(caller, bundledPrompt(PROMPT_RESOURCE));
	}

	public ProcessExtractor(SpecPromptCaller caller, String template) {
		this.caller = caller;
		this.template = template;
	}

	/**
	 * Reads a bundled prompt from the builder's resources.
	 * @param resource the classpath location of the prompt.
	 * @return the prompt template text.
	 */
	private static String bundledPrompt(String resource) {
		try (InputStream in = ProcessExtractor.class.getResourceAsStream(resource)) {
			if (in == null) {
				throw new IllegalStateException("prompt resource not found: " + resource);
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to load prompt " + resource + ": " + ex.getMessage(), ex);
		}
	}

	public String extract(String corpus) {
		return extract(corpus, null);
	}

	public String extract(String corpus, String model) {
		String user = "Below are the business-process documents for an application. Reconstruct the "
				+ "business processes and workflows they describe.\n\n" + PromptData.block("documents", corpus);
		return this.caller.call(this.template, user, model);
	}

	public String extractCodebase(String corpus) {
		String user = "Below is the source code and documentation of an application. Reconstruct the "
				+ "business processes the implementation carries, translating technical detail into "
				+ "business concepts. Everything you need is below: write the deliverable documents "
				+ "themselves in markdown, beginning with the first heading, rather than saying what "
				+ "you intend to do.\n\n<codebase>\n" + corpus + "\n</codebase>";
		return this.caller.call(this.template, user, null);
	}

}
