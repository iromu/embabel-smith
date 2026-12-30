/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import tools.jackson.databind.ObjectMapper;

/**
 * Writes an {@link MultiAgentSpec} to disk as one directory per spec.
 *
 * @author Ivan Rodriguez
 */
public class MultiAgentSpecWriter {

	private final ObjectMapper yaml = Yaml.mapper();

	private final AgentSpecWriter specWriter = new AgentSpecWriter();

	/**
	 * Writes the multi-agent-spec under {@code dir}, creating directories as needed.
	 * Refuses an agent name that is not a single directory name, or that two agents
	 * share, before any filesystem mutation.
	 * @param multiAgentSpec the multi-agent-spec to write
	 * @param dir the directory to write the multi-agent-spec under
	 * @return the directory the multi-agent-spec was written to
	 * @throws IllegalArgumentException if an agent name cannot name one directory
	 */
	public Path write(MultiAgentSpec multiAgentSpec, Path dir) throws IOException {
		// Every directory name is validated before anything is created or written: an
		// aliased name such as "x/../victim" resolves inside the directory but under a
		// different name than the one recorded for cleanup, so the stale pass would
		// delete the very directory this write just named.
		List<String> directoryNames = validatedDirectoryNames(multiAgentSpec);

		Files.createDirectories(dir);
		Files.writeString(dir.resolve("agents.yml"), this.yaml.writeValueAsString(multiAgentSpec.manifest()),
				StandardCharsets.UTF_8);

		Set<String> written = new HashSet<>(directoryNames);
		List<AgentSpec> agents = multiAgentSpec.agents();
		for (int index = 0; index < agents.size(); index++) {
			Path agentDir = SpecPaths.resolveUnder(dir, directoryNames.get(index));
			this.specWriter.write(agents.get(index), agentDir);
		}
		// The reader re-appends any agent-shaped directory the manifest does not list,
		// so a rewrite that dropped an agent would otherwise resurrect it on the next
		// read. The discovery rule is the reader's own: a subdirectory carrying a
		// manifest.yml; anything else in the directory is left alone.
		List<Path> stale;
		try (var directories = Files.list(dir)) {
			stale = directories.filter(Files::isDirectory)
				.filter((candidate) -> Files.isRegularFile(candidate.resolve("manifest.yml")))
				.filter((candidate) -> !written.contains(candidate.getFileName().toString()))
				.toList();
		}
		for (Path candidate : stale) {
			deleteTree(candidate);
		}
		return dir;
	}

	/**
	 * The directory name of every agent, in run order, as one validated set. A name that
	 * is not a single path segment (an alias such as {@code x/../victim}, a nested path)
	 * or a name two agents would share is refused here, before any filesystem mutation,
	 * rather than reconciled after writing. An unnamed agent keeps its positional
	 * fallback name.
	 * @param multiAgentSpec the spec whose agents are named
	 * @return the directory name of each agent, in run order
	 */
	private static List<String> validatedDirectoryNames(MultiAgentSpec multiAgentSpec) {
		List<String> names = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		int index = 0;
		for (AgentSpec spec : multiAgentSpec.agents()) {
			String name = specDirectoryName(spec, index++);
			if (!SpecPaths.isSingleSegment(name)) {
				throw new IllegalArgumentException(
						"refusing '" + name + "': an agent name must be a single file or directory name");
			}
			if (!seen.add(name)) {
				throw new IllegalArgumentException(
						"refusing '" + name + "': two agents of one spec cannot share a directory");
			}
			names.add(name);
		}
		return names;
	}

	/**
	 * Deletes a directory and everything under it.
	 * @param dir the directory to delete
	 */
	private static void deleteTree(Path dir) throws IOException {
		try (var paths = Files.walk(dir)) {
			for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(path);
			}
		}
	}

	/**
	 * The directory a spec is written under: its own name, which is also the name its
	 * manifest declares. An unnamed spec — one the model returned without a manifest name
	 * — falls back to its position so no spec is written into a shared directory.
	 * @param spec the spec to name a directory for
	 * @param index the spec's position in the multi-agent-spec
	 * @return the directory name
	 */
	private static String specDirectoryName(AgentSpec spec, int index) {
		String name = spec.name();
		return (name != null && !name.isBlank()) ? name : "agent-" + index;
	}

}
