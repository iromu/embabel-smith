/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import java.util.List;
import java.util.TreeSet;
import java.util.regex.Pattern;

import com.embabel.agent.skills.support.InstructionFileReferenceExtractor;

// A dangling file reference makes the reader's loader refuse the whole skill at load,
// logged at the reader and nowhere else, so it is refused here before publishing.
public final class SkillFileReferences {

	/** The files a published skill folder carries whatever the skill itself contains. */
	private static final List<String> ALWAYS_PUBLISHED = List.of("SKILL.md", "evals.json", "lifecycle.yml");

	/**
	 * A {@code scripts/<name>} path as the body wrote it, anchored so a bare word ending
	 * in "scripts" does not match. Read from the whole body, fences included — see
	 * {@link #unkeptScriptPromises}.
	 */
	private static final Pattern SCRIPT_PATH = Pattern.compile("(?:^|[^\\w/])(scripts/[\\w./-]*\\w)",
			Pattern.MULTILINE);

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
	 * The scripts the body tells the agent to run but the draft does not carry, as the
	 * findings a redraft is asked to resolve. Read from the whole body, fences included:
	 * unlike {@link #missing}, which defers to the platform extractor and so strips
	 * fenced code, a script named as a command to run inside a fence is a real promise.
	 * @param skill the drafted skill
	 * @return one finding per unkept promise, empty when the folder carries them all
	 */
	public static List<String> unkeptScriptPromises(Skill skill) {
		String body = skill.body();
		if (body == null || body.isBlank()) {
			return List.of();
		}
		TreeSet<String> carried = new TreeSet<>();
		skill.scripts().forEach((script) -> carried.add(normalize(script.path())));
		return SCRIPT_PATH.matcher(body)
			.results()
			.map((match) -> normalize(match.group(1)))
			.filter((path) -> !carried.contains(path))
			.distinct()
			.sorted()
			.map((path) -> "the body tells the agent to run " + path
					+ ", but the skill carries no such script: emit it under scripts/ or stop pointing at it")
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
