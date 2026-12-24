/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.lifecycle;

import java.util.List;

import org.iromu.embabel.smith.builder.improve.Detector;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// The content hash reads model fields, not files, so a step's references declaration must be canonicalised explicitly or a real behaviour change hashes to nothing.
class SpecContentHashTest {

	/**
	 * The hash {@link SpecContentHash} produced for {@link #pack(List, List) this pack}
	 * with no references declared, measured from the canonicalisation before the
	 * component was added to it.
	 */
	private static final String NO_REFERENCES = "6f46ceee70d4430368368c54e4a885a8194d9d22782f6b59922aa9249616fe9c";

	private final Detector detector = new Detector();

	@Test
	@DisplayName("a step that gained a reference declaration moves the hash")
	void gainedReferenceDrifts() {
		assertThat(SpecContentHash.of(pack(List.of("repo-map"), List.of())))
			.isNotEqualTo(SpecContentHash.of(pack(List.of(), List.of())))
			.isNotEqualTo(NO_REFERENCES);
	}

	@Test
	@DisplayName("and a step that lost one moves it just the same")
	void lostReferenceDrifts() {
		assertThat(SpecContentHash.of(pack(List.of(), List.of())))
			.as("deleting a declaration is as much a change as writing one")
			.isNotEqualTo(SpecContentHash.of(pack(List.of("repo-map"), List.of())));
	}

	@Test
	@DisplayName("a pack carrying no references hashes exactly as it did before")
	void aPackWithoutReferencesIsUnmoved() {
		assertThat(SpecContentHash.of(pack(List.of(), List.of()))).isEqualTo(NO_REFERENCES);
	}

	@Test
	@DisplayName("a declaration on any step counts, not only on the first")
	void everyStepIsCanonicalisedWithItsOwnDeclaration() {
		assertThat(SpecContentHash.of(pack(List.of(), List.of("repo-map"))))
			.as("the second step declares it, so the pack differs from the one that declares nothing")
			.isNotEqualTo(NO_REFERENCES)
			.isNotEqualTo(SpecContentHash.of(pack(List.of("repo-map"), List.of())));
	}

	@Test
	@DisplayName("the loop reports the drift a reference-only edit causes")
	void theDetectorNamesAReferenceOnlyEditAsContentDrift() {
		// The consumer, not just the number: a sidecar recorded against the pack before a
		// reference was added has to produce the "content drift" reason, which is the
		// sentence the improvement loop acts on.
		AgentSpec before = pack(List.of(), List.of());
		AgentSpec after = pack(List.of("repo-map"), List.of());
		LifecycleMetadata sidecar = new LifecycleMetadata(SpecContentHash.of(before), 1.0, LifecycleState.ACTIVE, "t");
		assertThat(this.detector.detect("drift-demo", after, sidecar, List.of()).reasons()).contains("content drift");
	}

	private static AgentSpec pack(List<String> firstRefs, List<String> secondRefs) {
		return new AgentSpec(new AgentSpecManifest("drift-demo", "1.0.0"),
				GoalStepSpec.exportedGoal("drift-demo", "goal drift-demo", "BackgroundMessage"),
				List.of(step("draft", firstRefs), step("check", secondRefs)), List.of());
	}

	private static ActionStepSpec step(String name, List<String> references) {
		return new ActionStepSpec(ActionStepSpec.STEP_TYPE, name, "step " + name, List.of("UserInput"),
				"BackgroundMessage", "perform " + name + " carefully {{userInput.content}}", null, null, null, null,
				null, null, null, references.stream().map(ReferenceSpec::of).toList());
	}

}
