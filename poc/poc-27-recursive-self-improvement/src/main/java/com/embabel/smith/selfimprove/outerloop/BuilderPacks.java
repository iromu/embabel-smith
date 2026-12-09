/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.selfimprove.outerloop;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.embabel.smith.common.io.AgentSpecReader;
import com.embabel.smith.common.model.ActionStepSpec;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.model.AgentSpecManifest;

/**
 * The builder's own packs, and the one mutation this loop is allowed to make to one.
 *
 * <p>
 * A candidate is a builder pack with a step prompt rewritten, not a pack assembled in
 * Java (design D8), so the loop's subject and the shipped flow are the same artifact. The
 * packs are read from the builder's {@code src/main/resources/specs} directory on disk
 * rather than through a class loader, because the reader's {@code Files.list} needs an
 * addressable directory.
 *
 * @author Ivan Rodriguez
 */
public final class BuilderPacks {

	private static final Path PACK_ROOT = Path.of("prod", "embabel-smith-builder", "src", "main", "resources", "specs");

	private static final int MAX_PARENTS = 8;

	private BuilderPacks() {
	}

	/**
	 * Read one builder pack off disk, from the directory the builder ships it in.
	 * @param packName the pack directory name, e.g. {@code builder-single-spec}
	 * @return the pack as the builder's own files declare it.
	 * @throws IllegalStateException when the pack is missing, naming every directory
	 * tried — a candidate cannot be built without it, so this is a refusal, not a
	 * fallback to a pack assembled in Java.
	 */
	public static AgentSpec load(String packName) {
		Path dir = packsRoot().resolve(packName);
		if (!Files.isDirectory(dir)) {
			throw new IllegalStateException("the builder pack '" + packName + "' is not at " + dir
					+ ". This loop mutates the builder's pack rather than assembling a candidate here, so"
					+ " there is no candidate to propose without it.");
		}
		try {
			return new AgentSpecReader().read(dir);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot read the builder pack at " + dir, ex);
		}
	}

	/**
	 * The pack with one step's prompt replaced, and nothing else. The pass-through is
	 * restated here rather than reused, because the builder's own
	 * {@code Refiner.withPrompt} is private and its public {@code refine} needs failure
	 * traces and a model call.
	 * @param pack the pack to mutate
	 * @param stepName the step whose prompt changes
	 * @param prompt the prompt to write into it
	 * @return a pack whose only difference from its parent is that one step's prompt.
	 * @throws IllegalArgumentException when the pack carries no step of that name, naming
	 * the steps it does carry — a mutation that silently changed nothing would score the
	 * parent twice and call the pair a comparison.
	 */
	public static AgentSpec withStepPrompt(AgentSpec pack, String stepName, String prompt) {
		List<ActionStepSpec> steps = new ArrayList<>(pack.steps());
		boolean mutated = false;
		for (int at = 0; at < steps.size(); at++) {
			ActionStepSpec step = steps.get(at);
			if (stepName.equals(step.name())) {
				steps.set(at,
						new ActionStepSpec(step.stepType(), step.name(), step.description(), step.inputTypeNames(),
								step.outputTypeName(), prompt, step.pre(), step.post(), step.cost(), step.value(),
								step.canRerun(), step.nullable(), step.toolGroups()));
				mutated = true;
			}
		}
		if (!mutated) {
			throw new IllegalArgumentException("the pack '" + pack.name() + "' carries no step '" + stepName + "'; its"
					+ " steps are " + steps.stream().map(ActionStepSpec::name).toList());
		}
		return new AgentSpec(pack.manifest(), pack.goal(), steps, pack.types());
	}

	/**
	 * The pack under a different name, which is what lets the archive tell two candidates
	 * apart: a variant's identifier is its pack name, and two variants sharing one name
	 * would score the same pack twice.
	 * @param pack the pack to rename
	 * @param name the name to carry
	 * @return a pack whose manifest differs in its name and in nothing else.
	 */
	public static AgentSpec renamed(AgentSpec pack, String name) {
		AgentSpecManifest manifest = pack.manifest();
		return new AgentSpec(new AgentSpecManifest(name, manifest.version(), manifest.defaultPlanner(),
				manifest.defaultModel(), manifest.sampleInput()), pack.goal(), pack.steps(), pack.types());
	}

	// Walks up from the working directory the way the other POCs locate agent-specs/.
	// A fixed relative path breaks as soon as the working directory is not the module.
	private static Path packsRoot() {
		List<String> tried = new ArrayList<>();
		for (Path dir = Path.of("").toAbsolutePath(); dir != null
				&& tried.size() < MAX_PARENTS; dir = dir.getParent()) {
			Path candidate = dir.resolve(PACK_ROOT);
			tried.add(candidate.toString());
			if (Files.isDirectory(candidate)) {
				return candidate;
			}
		}
		throw new IllegalStateException("cannot locate the builder's packs: looked for " + PACK_ROOT + " in " + tried);
	}

}
