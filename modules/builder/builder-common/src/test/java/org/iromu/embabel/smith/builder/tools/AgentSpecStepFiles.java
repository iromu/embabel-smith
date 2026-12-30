/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.iromu.embabel.smith.builder.core.BuilderAgentSpecPaths;

// Read as text, not through the spec API: the claim is about the shipped step files themselves, and a bare word match would also hit prompt prose and the example spec embedded inside a prompt.
final class AgentSpecStepFiles {

	/** A top-level {@code toolGroups:} key and the list lines that follow it. */
	private static final Pattern BLOCK = Pattern.compile("^toolGroups:[ \t]*\n((?:[ \t]*-.*\n?)*)", Pattern.MULTILINE);

	private static final Pattern ENTRY = Pattern.compile("-[ \t]*([A-Za-z_][A-Za-z0-9_-]*)");

	private AgentSpecStepFiles() {
	}

	/** Every shipped builder step file, by path. */
	static List<Path> all() throws IOException {
		try (var files = Files.walk(BuilderAgentSpecPaths.root())) {
			return files.filter((path) -> path.getFileName().toString().endsWith(".yml"))
				.filter((path) -> path.getParent().getFileName().toString().equals("steps"))
				.toList();
		}
	}

	/**
	 * Whether {@code stepFile} declares {@code role} as one of its {@code toolGroups}
	 * entries.
	 */
	static boolean declares(Path stepFile, String role) {
		try {
			return rolesIn(Files.readString(stepFile)).contains(role);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Unreadable step file " + stepFile, ex);
		}
	}

	/** The declared names, in the order they appear. */
	static List<String> roles(Path stepFile) throws IOException {
		return rolesIn(Files.readString(stepFile));
	}

	private static List<String> rolesIn(String stepText) {
		List<String> roles = new ArrayList<>();
		Matcher block = BLOCK.matcher(stepText);
		while (block.find()) {
			Matcher entry = ENTRY.matcher(block.group(1));
			while (entry.find()) {
				roles.add(entry.group(1));
			}
		}
		return roles;
	}

}
