/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.blueprint;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Headings are compared on letters and digits alone, because a model writes one
 * deliverable's name many ways.
 */
public final class BlueprintSplitter {

	/**
	 * The deliverables the discovery prompt asks for, in the order a reader meets them.
	 */
	public static final List<String> DELIVERABLES = List.of("BUSINESS_OVERVIEW.md", "ACTORS_AND_ROLES.md",
			"BUSINESS_PROCESSES.md", "WORKFLOWS.md", "BUSINESS_RULES.md", "STATES_AND_TRANSITIONS.md",
			"EXCEPTIONS_AND_EDGE_CASES.md");

	public Map<String, String> split(String answer) {
		if (answer == null || answer.isBlank()) {
			return Map.of();
		}
		List<String> lines = answer.lines().toList();
		Map<String, Integer> markers = markers(lines);
		if (markers.isEmpty()) {
			return Map.of();
		}
		List<Integer> positions = markers.values().stream().sorted().toList();
		Map<String, String> byHeading = new LinkedHashMap<>();
		for (Map.Entry<String, Integer> marker : markers.entrySet()) {
			int from = marker.getValue();
			int to = positions.stream().filter((position) -> position > from).findFirst().orElse(lines.size());
			byHeading.put(marker.getKey(), String.join("\n", lines.subList(from, to)).strip() + "\n");
		}
		Map<String, String> documents = new LinkedHashMap<>();
		for (String deliverable : DELIVERABLES) {
			if (byHeading.containsKey(deliverable)) {
				documents.put(deliverable, byHeading.get(deliverable));
			}
		}
		return documents;
	}

	private Map<String, Integer> markers(List<String> lines) {
		Map<String, Integer> claimed = new LinkedHashMap<>();
		for (String deliverable : DELIVERABLES) {
			int line = findMarker(lines, deliverable, claimed.values());
			if (line >= 0) {
				claimed.put(deliverable, line);
			}
		}
		Map<String, Integer> byHeading = new LinkedHashMap<>();
		claimed.entrySet()
			.stream()
			.sorted(Map.Entry.comparingByValue())
			.forEachOrdered((entry) -> byHeading.put(entry.getKey(), entry.getValue()));
		return byHeading;
	}

	private static int findMarker(List<String> lines, String deliverable, Collection<Integer> taken) {
		List<String> keys = keysOf(deliverable);
		int spelledOut = -1;
		int prefix = -1;
		int mention = -1;
		boolean fenced = false;
		for (int line = 0; line < lines.size(); line++) {
			String text = lines.get(line);
			if (text.stripLeading().startsWith("```")) {
				fenced = !fenced;
				continue;
			}
			if (fenced || !text.stripLeading().startsWith("#") || taken.contains(line)) {
				continue;
			}
			String heading = normalize(text.replaceFirst("^#+\\s*", ""));
			if (keys.stream().anyMatch((key) -> heading.equals(key) || heading.startsWith(key + "md"))) {
				spelledOut = first(spelledOut, line);
			}
			else if (keys.stream().anyMatch(heading::startsWith)) {
				prefix = first(prefix, line);
			}
			else if (keys.stream().anyMatch(heading::contains)) {
				mention = first(mention, line);
			}
		}
		return first(spelledOut, first(prefix, mention));
	}

	private static int first(int chosen, int candidate) {
		return (chosen >= 0) ? chosen : candidate;
	}

	private static List<String> keysOf(String deliverable) {
		String stem = normalize(deliverable.replace(".md", ""));
		return List.of(stem, stem.replace("and", ""));
	}

	private static String normalize(String text) {
		return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}

}
