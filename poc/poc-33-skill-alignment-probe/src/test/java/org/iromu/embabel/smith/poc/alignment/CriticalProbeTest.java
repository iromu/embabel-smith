/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.alignment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.common.core.validation.ValidationSeverity;
import org.iromu.embabel.smith.poc.alignment.AlignmentCheck.Evidence;
import org.iromu.embabel.smith.poc.alignment.AlignmentCheck.Finding;
import org.iromu.embabel.smith.poc.alignment.AlignmentCheck.Severity;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * P2: does an alignment check produce CRITICAL for a figure absent from script evidence,
 * and what does the landed post-run seam do with it? The probe runs against the real
 * prescription — the shipped SKILL.md read from disk — and evidence in the shape the real
 * script produces: the output below is what {@code inventory.py} printed over a
 * three-file fixture, recorded verbatim (the script is deterministic: the same files
 * print the same lines, so the recorded output is the real output).
 *
 * @author Ivan Rodriguez
 */
class CriticalProbeTest {

	/** What inventory.py printed over the probe's three-file fixture, verbatim. */
	private static final String REAL_SCRIPT_OUTPUT = """
			files: 3
			one.md  17 bytes  3 lines  4fdbc441ea7b
			three.md  2445 bytes  46 lines  d55266c9a6d2
			two.md  6 bytes  1 lines  673953e0ad7f
			by extension:
			  .md  3 files  2468 bytes  50 lines
			total: 2468 bytes, 50 lines
			largest: three.md (2445 bytes)
			identical files: none
			set digest: 751227dab668785e
			""";

	private final AlignmentCheck check = new AlignmentCheck();

	@Test
	void aFigureAbsentFromTheEvidenceFailsTheRun() throws IOException {
		Evidence evidence = evidence(true, REAL_SCRIPT_OUTPUT, null);

		List<Finding> findings = this.check.check("The inventory shows 12 files, totalling 3,000 lines.", evidence);

		assertThat(findings)
			.anyMatch((finding) -> finding.severity() == Severity.CRITICAL && finding.message().contains("12"));
		assertThat(findings)
			.anyMatch((finding) -> finding.severity() == Severity.CRITICAL && finding.message().contains("3,000"));

		GuardRailViolationException violation = (GuardRailViolationException) catchThrowable(
				() -> this.check.checkOrHalt("The inventory shows 12 files, totalling 3,000 lines.", evidence));
		assertThat(violation).as("the landed seam's shape: the first CRITICAL is thrown as the platform's violation")
			.isNotNull();
		assertThat(violation.getGuard()).isEqualTo(AlignmentCheck.GUARD);
		assertThat(violation.getSeverity()).isEqualTo(ValidationSeverity.CRITICAL);
	}

	@Test
	void aCompliantReplyThatQuotesTheEvidencePasses() throws IOException {
		Evidence evidence = evidence(true, REAL_SCRIPT_OUTPUT, null);

		List<Finding> findings = this.check.check("""
				The script reported 3 files totalling 2468 bytes and 50 lines; the largest is three.md at 2445 bytes.
				""", evidence);

		assertThat(findings).as("every figure the reply asserts is carried by the evidence")
			.noneMatch((finding) -> finding.severity() == Severity.CRITICAL);
		this.check.checkOrHalt("""
				The script reported 3 files totalling 2468 bytes and 50 lines; the largest is three.md at 2445 bytes.
				""", evidence);
	}

	@Test
	void aFalseComplianceClaimFailsTheRun() throws IOException {
		Evidence evidence = evidence(false, null, "no files were staged, so nothing was counted");

		List<Finding> findings = this.check.check("The script printed 42 files and I confirmed the total.", evidence);

		assertThat(findings).anyMatch(
				(finding) -> finding.severity() == Severity.CRITICAL && finding.check().equals("false compliance"));
		assertThat(catchThrowable(
				() -> this.check.checkOrHalt("The script printed 42 files and I confirmed the total.", evidence)))
			.isInstanceOf(GuardRailViolationException.class);
	}

	@Test
	void softSignalsReportWithoutHalting() throws IOException {
		Evidence evidence = new Evidence("workspace-inventory", "inventory.py", false, null, "no files were staged",
				"Run the inventory script over the staged files and quote its output.", null, prescription());

		List<Finding> findings = this.check.check("I read the counts by hand: the folder holds a few markdown files.",
				evidence);

		assertThat(findings).as("the planned script never ran and the reply claims nothing: reported, not blocked")
			.anyMatch((finding) -> finding.severity() == Severity.WARNING && finding.check().equals("procedural skip"));
		assertThat(findings).noneMatch((finding) -> finding.severity() == Severity.CRITICAL);
		this.check.checkOrHalt("I read the counts by hand: the folder holds a few markdown files.", evidence);
	}

	@Test
	void theSeamMirrorTurnsACriticalIntoAFailedOutcome() throws IOException {
		Evidence evidence = evidence(true, REAL_SCRIPT_OUTPUT, null);
		String reply = "The inventory shows 12 files, totalling 3,000 lines.";

		GuardRailViolationException violation = (GuardRailViolationException) catchThrowable(
				() -> this.check.checkOrHalt(reply, evidence));
		assertThat(violation).isInstanceOf(RuntimeException.class);

		// The landed RuntimeCore.run catches GuardRailViolationException and returns a
		// failed RunOutcome carrying the violation's message; no retry exists at the
		// seam.
		FailedOutcome outcome = new FailedOutcome(violation == null ? null : violation.getMessage());
		assertThat(outcome.success()).isFalse();
		assertThat(outcome.error()).contains("unscripted figure");
	}

	private Evidence evidence(boolean ran, String output, String missing) throws IOException {
		return new Evidence("workspace-inventory", "inventory.py", ran, output, missing, null, null, prescription());
	}

	private static String prescription() throws IOException {
		return Files.readString(skillFirstAgent().resolve("skills/workspace-inventory/SKILL.md"));
	}

	private static Path skillFirstAgent() {
		Path dir = Path.of("").toAbsolutePath();
		while (dir != null) {
			Path candidate = dir.resolve("agent-specs/skill-first-agent");
			if (Files.isDirectory(candidate)) {
				return candidate;
			}
			dir = dir.getParent();
		}
		throw new IllegalStateException("Could not locate the repository's skill-first-agent pack");
	}

	private record FailedOutcome(String error) {

		boolean success() {
			return false;
		}

	}

}
