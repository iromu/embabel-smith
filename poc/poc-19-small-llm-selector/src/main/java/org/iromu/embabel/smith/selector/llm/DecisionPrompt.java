/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selector.llm;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.hubspot.jinjava.Jinjava;
import com.hubspot.jinjava.JinjavaConfig;
import org.iromu.embabel.smith.retrieval.SpecEntry;

/**
 * The two prompt formats POC 19 measures the model under, and the parsers that map its
 * replies back to a candidate id.
 *
 * @author Ivan Rodriguez
 */
public final class DecisionPrompt {

	/** The two measured prompt formats. */
	public enum Format {

		/**
		 * The model's typed-decision contract: lettered options, single-letter answer.
		 */
		ID,
		/** Free-form: numbered options, "reply with only the number" answer. */
		OOD

	}

	private static final Pattern FIRST_NUMBER = Pattern.compile("\\d+");

	private static final Jinjava JINJA = new Jinjava(JinjavaConfig.newBuilder()
		.withFailOnUnknownTokens(true)
		.withTrimBlocks(true)
		.withLstripBlocks(true)
		.withKeepTrailingNewline(true)
		.build());

	private DecisionPrompt() {
	}

	/**
	 * Build the prompt for {@code format}: the query plus one option line per candidate.
	 * @param format the prompt format to build
	 * @param query the user request to select a spec for
	 * @param candidates the spec candidates to offer as options
	 * @return the prompt text
	 */
	public static String build(Format format, String query, List<SpecEntry> candidates) {
		StringBuilder options = new StringBuilder();
		for (int i = 0; i < candidates.size(); i++) {
			SpecEntry candidate = candidates.get(i);
			String label = (format != Format.ID) ? String.valueOf(i + 1) : String.valueOf((char) ('A' + i));
			options.append(label)
				.append(". ")
				.append(candidate.name())
				.append(" — ")
				.append(candidate.description())
				.append('\n');
		}
		if (format == Format.ID) {
			return render("/prompts/select_spec_id.jinja", Map.of("query", query, "options", options.toString()));
		}
		return render("/prompts/select_spec_ood.jinja", Map.of("query", query, "options", options.toString()));
	}

	private static String render(String resource, Map<String, ?> context) {
		try (InputStream in = DecisionPrompt.class.getResourceAsStream(resource)) {
			if (in == null) {
				throw new IllegalStateException("prompt resource not found: " + resource);
			}
			return JINJA.render(new String(in.readAllBytes(), StandardCharsets.UTF_8), context);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to load prompt " + resource + ": " + ex.getMessage(), ex);
		}
	}

	public static String parse(Format format, String reply, List<SpecEntry> candidates) {
		if (reply == null || reply.isBlank() || candidates.isEmpty()) {
			return null;
		}
		String text = reply.strip();
		if (format == Format.ID) {
			char first = Character.toUpperCase(text.charAt(0));
			if (first < 'A' || first > 'Z') {
				return null;
			}
			int index = first - 'A';
			return (index >= candidates.size()) ? null : candidates.get(index).id();
		}
		Matcher matcher = FIRST_NUMBER.matcher(text);
		if (matcher.find()) {
			int index = Integer.parseInt(matcher.group()) - 1;
			return (index < 0 || index >= candidates.size()) ? null : candidates.get(index).id();
		}
		String lower = text.toLowerCase();
		for (SpecEntry candidate : candidates) {
			if (lower.contains(candidate.name().toLowerCase())) {
				return candidate.id();
			}
		}
		return null;
	}

}
