/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import java.util.List;
import java.util.TreeSet;

import com.embabel.agent.skills.support.InstructionFileReferenceExtractor;

// A dangling file reference makes the reader's loader refuse the whole skill at load,
// logged at the reader and nowhere else, so it is refused here before publishing.
public final class SkillFileReferences {

	/** The files a published skill folder carries whatever the skill itself contains. */
	private static final List<String> ALWAYS_PUBLISHED = List.of("SKILL.md", "evals.json", "lifecycle.yml");

	private SkillFileReferences() {
	}

	/**
	 * The files the body names that the published folder will not contain.
	 * @param skill the skill about to be published
	 * @return the dangling paths, sorted and deduplicated, empty when the folder says
	 * everything the body says
	 */
	public static List<String> missing(Skill skill) {
		TreeSet<String> carried = new TreeSet<>(ALWAYS_PUBLISHED);
		skill.scripts().forEach((script) -> carried.add(script.path()));
		return InstructionFileReferenceExtractor.INSTANCE.extract(skill.body())
			.stream()
			.filter((reference) -> !carried.contains(normalize(reference)))
			.map(SkillFileReferences::normalize)
			.distinct()
			.sorted()
			.toList();
	}

	/**
	 * The path as the folder would resolve it: the extractor already strips a leading
	 * {@code ./}, and a trailing separator means a directory rather than a file the
	 * builder can carry.
	 * @param reference the reference as the body wrote it.
	 * @return the path to compare against the folder.
	 */
	private static String normalize(String reference) {
		String path = reference.trim();
		if (path.startsWith("./")) {
			path = path.substring(2);
		}
		path = path.replaceAll("/+$", "");
		return path.isEmpty() ? reference : path;
	}

}
