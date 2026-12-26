/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the script-promise check the redraft loop feeds on. A skill whose
 * body tells the agent to run a {@code scripts/<name>.js} it does not carry is an
 * artifact that cannot do what it says, and the check names it so a redraft can emit the
 * script or drop the promise. No model endpoint and no evaluator is involved.
 *
 * @author Ivan Rodriguez
 */
class SkillFileReferencesTest {

	private static final String DESCRIPTION = "Process a delivery invoice and total it.";

	private static Skill withBody(String body) {
		return new Skill("invoice-checker", DESCRIPTION, body);
	}

	@Nested
	class AScriptTheBodyNamesButTheFolderLacks {

		@Test
		void isNamedWhenTheBodyPointsAtItInProse() {
			Skill skill = withBody("Run scripts/compute_total.js and quote what it printed.");

			assertThat(SkillFileReferences.unkeptScriptPromises(skill)).singleElement()
				.satisfies((finding) -> assertThat(finding).contains("scripts/compute_total.js")
					.contains("emit it under scripts/ or stop pointing at it"));
		}

		@Test
		void isNamedWhenThePromiseSitsInsideAFencedCodeBlock() {
			// The case the platform extractor used by missing() is blind to: it strips
			// fences, so a script named as a command to run inside one slips past it.
			// This
			// check reads the whole body, so the promise is named.
			Skill skill = withBody("""
					## Step 2 — Run the computation script

					```
					echo '<invoice>' | scripts/compute_total.js --discount 10
					```
					""");

			assertThat(SkillFileReferences.unkeptScriptPromises(skill)).singleElement()
				.satisfies((finding) -> assertThat(finding).contains("scripts/compute_total.js"));
		}

		@Test
		void isNamedOnceWhenTheBodyNamesTheSameScriptTwice() {
			Skill skill = withBody("Run scripts/compute_total.js.\nAgain: scripts/compute_total.js is the source.");

			assertThat(SkillFileReferences.unkeptScriptPromises(skill)).hasSize(1);
		}

		@Test
		void everyPromiseIsNamedWhenTheBodyNamesSeveralScripts() {
			Skill skill = withBody("Run scripts/total.js, then scripts/discount.js.");

			assertThat(SkillFileReferences.unkeptScriptPromises(skill))
				.anyMatch((finding) -> finding.contains("scripts/total.js"))
				.anyMatch((finding) -> finding.contains("scripts/discount.js"));
		}

	}

	@Nested
	class AFolderThatKeepsItsPromises {

		@Test
		void namesNothingWhenTheCarriedScriptIsTheOneNamed() {
			Skill skill = new Skill("invoice-checker", DESCRIPTION, "Run scripts/compute_total.js.",
					List.of(SkillScript.of("scripts/compute_total.js", "const n = stdin;")));

			assertThat(SkillFileReferences.unkeptScriptPromises(skill)).isEmpty();
		}

		@Test
		void namesNothingForASkillThatComputesNothing() {
			Skill skill = withBody("Compare each reading with the stored range and escalate a breach.");

			assertThat(SkillFileReferences.unkeptScriptPromises(skill)).isEmpty();
		}

		@Test
		void namesNothingForABareScriptsMentionWithoutAFile() {
			Skill skill = withBody("The scripts/ folder is where a skill keeps its helpers.");

			assertThat(SkillFileReferences.unkeptScriptPromises(skill)).isEmpty();
		}

		@Test
		void namesNothingForAReferenceOutsideTheScriptsDirectory() {
			// The check is scripts-only: a dangling assets/ or references/ link is the
			// reference gate's concern, not this one's.
			Skill skill = withBody("[The receipt form](assets/receipt.pdf) is the record.");

			assertThat(SkillFileReferences.unkeptScriptPromises(skill)).isEmpty();
		}

	}

}
