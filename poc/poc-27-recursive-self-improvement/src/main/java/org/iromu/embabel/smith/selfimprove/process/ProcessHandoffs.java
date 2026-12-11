/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.process;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.ToDoubleFunction;

import org.iromu.embabel.smith.builder.core.AgentsPackRepair;
import org.iromu.embabel.smith.builder.core.Candidate;
import org.iromu.embabel.smith.common.io.AgentsPackReader;
import org.iromu.embabel.smith.common.io.AgentsPackWriter;
import org.iromu.embabel.smith.common.model.AgentsPack;
import org.iromu.embabel.smith.common.validation.AgentsPackValidationResult;
import org.iromu.embabel.smith.common.validation.AgentsPackValidator;

/**
 * The hand-off gate for a generated process, run without a build.
 *
 * @author Ivan Rodriguez
 */
public final class ProcessHandoffs {

	private ProcessHandoffs() {
	}

	/**
	 * Writes the draft as a pack folder, validates what reads back, reorders a cycle once
	 * the product's repair will, and scores only what survives.
	 * @param draft the generated process to check
	 * @param packDir the folder to write it to
	 * @param evalScore the stand-in for the eval the product would run; only called for a
	 * process that validated
	 * @return the verdict: the process as read back and reordered, its validation, the
	 * reorders performed, and the candidate the build would carry
	 */
	public static Verdict verify(AgentsPack draft, Path packDir, ToDoubleFunction<AgentsPack> evalScore) {
		AgentsPack process = roundTrip(draft, packDir);
		AgentsPackValidationResult validation = new AgentsPackValidator().validate(process);
		int reorders = 0;
		if (validation.hasCycle()) {
			AgentsPackRepair.Result repaired = AgentsPackRepair.repair(process, validation);
			process = repaired.agentsPack();
			validation = repaired.validation();
			reorders = repaired.attempts();
		}
		String name = process.process();
		if (!validation.isValid()) {
			return new Verdict(process, validation, reorders, Candidate.multiAgent(name, false, null), packDir);
		}
		return new Verdict(process, validation, reorders,
				Candidate.multiAgent(name, true, evalScore.applyAsDouble(process)), packDir);
	}

	/**
	 * Writes the process and reads the folder back, so the validation that follows judges
	 * the artifact rather than the in-memory draft.
	 * @param draft the process to write
	 * @param packDir the folder to write it to
	 * @return the process as the folder declares it, in the run order its manifest
	 * records
	 */
	private static AgentsPack roundTrip(AgentsPack draft, Path packDir) {
		try {
			new AgentsPackWriter().write(draft, packDir);
			return new AgentsPackReader().read(packDir);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to write and re-read the process folder at " + packDir, ex);
		}
	}

	/**
	 * The outcome of checking one process's hand-offs.
	 *
	 * @param process the process as read back from disk, after any reorder repair
	 * @param validation the validation of that process, whose issues name what is unsound
	 * @param reorders the number of reorders {@link AgentsPackRepair} performed
	 * @param candidate the candidate a build would carry for this process, with no score
	 * when it did not validate
	 * @param packDir the folder the process was written to
	 */
	public record Verdict(AgentsPack process, AgentsPackValidationResult validation, int reorders, Candidate candidate,
			Path packDir) {

		/**
		 * Whether the process reached scoring at all.
		 * @return whether a score was recorded for this candidate
		 */
		public boolean scored() {
			return this.candidate.score() != null;
		}

		/**
		 * The hand-off findings, empty when the process is sound.
		 * @return the validation issue messages, in validation order
		 */
		public List<String> issues() {
			return this.validation.issues();
		}
	}

}
