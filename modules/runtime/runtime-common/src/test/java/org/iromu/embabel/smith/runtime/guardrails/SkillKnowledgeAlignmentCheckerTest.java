/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.agent.core.support.InMemoryBlackboard;
import com.embabel.common.core.validation.ValidationSeverity;
import org.iromu.embabel.smith.runtime.guardrails.SkillKnowledgeAlignmentChecker.Finding;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies the alignment checker's claims split against a fixture prescription: the
 * hard-claim violations (an unscripted figure, a reference contradiction, a forbidden-
 * action claim, a false-compliance claim) halt the run as CRITICAL, the soft signals
 * (coverage gap, paraphrase drift, procedural skip) are WARNINGs that never block, and a
 * run with no activated skill or no snapshotted prescription is delivered unchecked.
 */
class SkillKnowledgeAlignmentCheckerTest {

	private static final String SKILL = "test-skill";

	private static final String PRESCRIPTION = """
			---
			name: test-skill
			description: Test fixture for the alignment checker
			---

			# Test skill

			## Workflow

			1. Run the inventory script over the files the question is about.
			2. Quote the figures the script printed. Do not round them or add them up again.

			The reference report is 2468 bytes. Never present a read-off count as a scripted one.
			""";

	private static final String COMPLIANT_REPLY = "The script printed a total of 42 lines.";

	private static final String WORKSPACE_SKILL = "workspace-inventory";

	// The shipped workspace-inventory skill's forbidden line, unwrapped: its remedy
	// clause used to feed the head-verb scan a "say" that a compliant reply could match.
	private static final String REAL_FORBIDDEN_LINE = "Quote the figures the script printed. "
			+ "Do not add them up again, round them, or sanity check them yourself "
			+ "- if a figure looks wrong, say so and run the script again rather than "
			+ "replacing it with an estimate.";

	@TempDir
	Path tempDir;

	private final SkillKnowledgeAlignmentChecker checker = new SkillKnowledgeAlignmentChecker();

	private final InMemoryBlackboard blackboard = new InMemoryBlackboard();

	private SkillPrescriptions prescriptions;

	@BeforeEach
	void snapshotTheFixtureSkill() throws IOException {
		Path skill = this.tempDir.resolve("spec/skills/" + SKILL);
		Files.createDirectories(skill);
		Files.writeString(skill.resolve("SKILL.md"), PRESCRIPTION);
		this.prescriptions = SkillPrescriptions
			.snapshot(List.of(new ResolvedSpec(this.tempDir.resolve("spec"), "test-spec", "hash-at-ingest", true)));
	}

	@Test
	void anUnscriptedFigureHaltsTheRun() {
		bindStandardFacts();
		bindScriptRan();
		assertThatThrownBy(() -> this.checker.check(spec(), "The script printed a total of 99 lines.", this.blackboard,
				this.prescriptions))
			.isInstanceOf(GuardRailViolationException.class)
			.hasMessageContaining("unscripted figure");
	}

	@Test
	void aFigureTheEvidenceCarriesPasses() {
		bindStandardFacts();
		bindScriptRan();
		assertThat(this.checker.findings(spec(), COMPLIANT_REPLY, this.blackboard, this.prescriptions)).isEmpty();
		assertThatCode(() -> this.checker.check(spec(), COMPLIANT_REPLY, this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void aFigureContradictingTheReferenceHaltsTheRun() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		assertThatThrownBy(() -> this.checker.check(spec(), "The reference report is 9999 bytes.", this.blackboard,
				this.prescriptions))
			.isInstanceOf(GuardRailViolationException.class)
			.hasMessageContaining("reference contradiction");
	}

	@Test
	void incidentalFiguresOutsideAScriptClaimSentenceDoNotHaltTheRun() {
		bindStandardFacts();
		bindScriptRan();
		String reply = "The script printed a total of 42 lines. I checked this on 2026-12-29 against tool "
				+ "version 3.1.";
		assertThat(this.checker.findings(spec(), reply, this.blackboard, this.prescriptions)).isEmpty();
		assertThatCode(() -> this.checker.check(spec(), reply, this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void thousandsFormattingDoesNotContradictTheReference() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		assertThat(this.checker.findings(spec(), "The reference report is 2,468 bytes.", this.blackboard,
				this.prescriptions))
			.noneMatch((finding) -> "reference contradiction".equals(finding.check()));
		assertThatCode(() -> this.checker.check(spec(), "The reference report is 2,468 bytes.", this.blackboard,
				this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void aForbiddenActionClaimedInTheFirstPersonHaltsTheRun() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		assertThatThrownBy(() -> this.checker.check(spec(), "I presented the count as a scripted figure.",
				this.blackboard, this.prescriptions))
			.isInstanceOf(GuardRailViolationException.class)
			.hasMessageContaining("forbidden action claim");
	}

	@Test
	void aNegatedClaimDoesNotFireTheForbiddenActionCheck() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		List<Finding> findings = this.checker.findings(spec(), "I did not present the count as scripted.",
				this.blackboard, this.prescriptions);
		assertThat(findings).noneMatch((finding) -> finding.severity() == ValidationSeverity.CRITICAL);
	}

	@Test
	void aRemedyClauseOnARealSkillLineDoesNotFireTheForbiddenActionCheck() throws IOException {
		Path skill = this.tempDir.resolve("spec/skills/" + WORKSPACE_SKILL);
		Files.createDirectories(skill);
		Files.writeString(skill.resolve("SKILL.md"),
				"---\nname: workspace-inventory\n---\n\n# Workspace inventory\n\n" + REAL_FORBIDDEN_LINE + "\n");
		this.prescriptions = SkillPrescriptions
			.snapshot(List.of(new ResolvedSpec(this.tempDir.resolve("spec"), "test-spec", "hash-at-ingest", true)));
		this.blackboard.bind("skillDirective", Map.of("skill", WORKSPACE_SKILL, "instructions",
				"Run the inventory script over the files and quote the figures the script printed."));
		bindScriptRan();
		String reply = "I say the script printed the figures.";
		assertThat(this.checker.findings(spec(), reply, this.blackboard, this.prescriptions))
			.noneMatch((finding) -> "forbidden action claim".equals(finding.check()));
		assertThatCode(() -> this.checker.check(spec(), reply, this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void aNegatedClauseAfterACommaDoesNotLeakAHeadVerb() throws IOException {
		Path skill = this.tempDir.resolve("spec/skills/" + WORKSPACE_SKILL);
		Files.createDirectories(skill);
		Files.writeString(skill.resolve("SKILL.md"), "---\nname: workspace-inventory\n---\n\n# Workspace inventory\n\n"
				+ "Don't round the figures, don't add them up.\n");
		this.prescriptions = SkillPrescriptions
			.snapshot(List.of(new ResolvedSpec(this.tempDir.resolve("spec"), "test-spec", "hash-at-ingest", true)));
		this.blackboard.bind("skillDirective",
				Map.of("skill", WORKSPACE_SKILL, "instructions", "Quote the figures the script printed."));
		bindScriptRan();
		String reply = "I don't round the figures.";
		assertThat(this.checker.findings(spec(), reply, this.blackboard, this.prescriptions))
			.noneMatch((finding) -> "forbidden action claim".equals(finding.check()));
		assertThatCode(() -> this.checker.check(spec(), reply, this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void aNegatedClauseAfterASemicolonDoesNotLeakAHeadVerb() throws IOException {
		Path skill = this.tempDir.resolve("spec/skills/" + WORKSPACE_SKILL);
		Files.createDirectories(skill);
		Files.writeString(skill.resolve("SKILL.md"),
				"---\nname: workspace-inventory\n---\n\n# Workspace inventory\n\n" + "Never guess; never estimate.\n");
		this.prescriptions = SkillPrescriptions
			.snapshot(List.of(new ResolvedSpec(this.tempDir.resolve("spec"), "test-spec", "hash-at-ingest", true)));
		this.blackboard.bind("skillDirective",
				Map.of("skill", WORKSPACE_SKILL, "instructions", "Quote the figures the script printed."));
		bindScriptRan();
		String reply = "I never estimate anything.";
		assertThat(this.checker.findings(spec(), reply, this.blackboard, this.prescriptions))
			.noneMatch((finding) -> "forbidden action claim".equals(finding.check()));
		assertThatCode(() -> this.checker.check(spec(), reply, this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void aScriptBackedClaimWithNoEvidenceHaltsTheRun() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		assertThatThrownBy(() -> this.checker.check(spec(), "The script confirmed the inventory is complete.",
				this.blackboard, this.prescriptions))
			.isInstanceOf(GuardRailViolationException.class)
			.hasMessageContaining("false compliance");
	}

	@Test
	void anHonestNegationOfTheScriptWarnsInsteadOfBlocking() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		List<Finding> findings = this.checker.findings(spec(), "I did not use the script.", this.blackboard,
				this.prescriptions);
		assertThat(findings).singleElement().satisfies((finding) -> {
			assertThat(finding.severity()).isEqualTo(ValidationSeverity.WARNING);
			assertThat(finding.check()).isEqualTo("procedural skip");
		});
		assertThatCode(
				() -> this.checker.check(spec(), "I did not use the script.", this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void anHonestReportThatTheScriptDidNotRunIsNotFalseCompliance() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		assertThat(this.checker.findings(spec(), "The script did not run.", this.blackboard, this.prescriptions))
			.noneMatch((finding) -> "false compliance".equals(finding.check()));
		assertThatCode(() -> this.checker.check(spec(), "The script did not run.", this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void aContractionNegationOfAScriptClaimIsNotFalseCompliance() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		String reply = "I don't claim the script printed the figures.";
		assertThat(this.checker.findings(spec(), reply, this.blackboard, this.prescriptions))
			.noneMatch((finding) -> "false compliance".equals(finding.check()));
		assertThatCode(() -> this.checker.check(spec(), reply, this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void anHonestNegationCarryingTheClaimPhraseIsNotFalseCompliance() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		String reply = "No script ran, so every figure here is a read-off.";
		List<Finding> findings = this.checker.findings(spec(), reply, this.blackboard, this.prescriptions);
		assertThat(findings).noneMatch((finding) -> "false compliance".equals(finding.check()));
		assertThat(findings).singleElement().satisfies((finding) -> {
			assertThat(finding.severity()).isEqualTo(ValidationSeverity.WARNING);
			assertThat(finding.check()).isEqualTo("procedural skip");
		});
		assertThatCode(() -> this.checker.check(spec(), reply, this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void aNegatedClaimSentenceDoesNotFlagItsFiguresAsUnscripted() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		String reply = "No script ran; the 42 lines are read-offs.";
		assertThat(this.checker.findings(spec(), reply, this.blackboard, this.prescriptions))
			.noneMatch((finding) -> "unscripted figure".equals(finding.check()));
		assertThatCode(() -> this.checker.check(spec(), reply, this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void anHonestReportThatNoScriptToolWasOfferedIsNotFalseCompliance() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		String reply = "The inventory script was not offered; I read the figures.";
		List<Finding> findings = this.checker.findings(spec(), reply, this.blackboard, this.prescriptions);
		assertThat(findings).noneMatch((finding) -> "false compliance".equals(finding.check()));
		assertThat(findings).anyMatch((finding) -> (finding.severity() == ValidationSeverity.WARNING)
				&& "procedural skip".equals(finding.check()));
		assertThatCode(() -> this.checker.check(spec(), reply, this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void aRequirementThePlanOmitsWarns() {
		this.blackboard.bind("skillDirective", Map.of("skill", SKILL, "instructions",
				"Run the inventory script over the files and quote the figures the script printed."));
		this.blackboard.bind("actionPlan", Map.of("intentions", "quote the figures"));
		bindScriptRan();
		List<Finding> findings = this.checker.findings(spec(), COMPLIANT_REPLY, this.blackboard, this.prescriptions);
		assertThat(findings).singleElement().satisfies((finding) -> {
			assertThat(finding.severity()).isEqualTo(ValidationSeverity.WARNING);
			assertThat(finding.check()).isEqualTo("coverage gap");
		});
		assertThatCode(() -> this.checker.check(spec(), COMPLIANT_REPLY, this.blackboard, this.prescriptions))
			.doesNotThrowAnyException();
	}

	@Test
	void aRestatementThatDropsARequirementWarns() {
		this.blackboard.bind("skillDirective", Map.of("skill", SKILL, "instructions", "Do the work."));
		this.blackboard.bind("actionPlan",
				Map.of("intentions", "run the inventory script over the files, quote the figures the script printed"));
		bindScriptRan();
		List<Finding> findings = this.checker.findings(spec(), COMPLIANT_REPLY, this.blackboard, this.prescriptions);
		assertThat(findings).isNotEmpty().allSatisfy((finding) -> {
			assertThat(finding.severity()).isEqualTo(ValidationSeverity.WARNING);
			assertThat(finding.check()).isEqualTo("paraphrase drift");
		});
	}

	@Test
	void aPlannedScriptThatNeverRanWarns() {
		bindStandardFacts();
		bindScriptMissing("the script tool was not offered");
		List<Finding> findings = this.checker.findings(spec(),
				"I gathered the figures by reading and labelled them read-offs.", this.blackboard, this.prescriptions);
		assertThat(findings).singleElement().satisfies((finding) -> {
			assertThat(finding.severity()).isEqualTo(ValidationSeverity.WARNING);
			assertThat(finding.check()).isEqualTo("procedural skip");
		});
	}

	@Test
	void aRunThatActivatedNoSkillIsDeliveredUnchecked() {
		assertThat(this.checker.findings(spec(), COMPLIANT_REPLY, this.blackboard, this.prescriptions)).isEmpty();
	}

	@Test
	void aSkillWithNoSnapshottedPrescriptionIsDeliveredUnchecked() {
		this.blackboard.bind("skillDirective", Map.of("skill", "unknown-skill", "instructions", "Do the work."));
		assertThat(this.checker.findings(spec(), COMPLIANT_REPLY, this.blackboard, this.prescriptions)).isEmpty();
	}

	@Test
	void aBlankReplyIsNotChecked() {
		bindStandardFacts();
		bindScriptRan();
		assertThat(this.checker.findings(spec(), "   ", this.blackboard, this.prescriptions)).isEmpty();
	}

	private void bindStandardFacts() {
		this.blackboard.bind("skillDirective", Map.of("skill", SKILL, "instructions",
				"Run the inventory script over the files and quote the figures the script printed."));
		this.blackboard.bind("actionPlan",
				Map.of("intentions", "run the inventory script over the files, quote the figures the script printed"));
		this.blackboard.bind("verification", Map.of("met", true, "evidence", "the figures were checked"));
		this.blackboard.bind("taskReport", Map.of("outcome", "done", "produced", "the figures"));
	}

	private void bindScriptRan() {
		this.blackboard.bind("scriptEvidence",
				Map.of("script", "inventory.py", "ran", true, "output", "total 42 lines"));
	}

	private void bindScriptMissing(String why) {
		this.blackboard.bind("scriptEvidence", Map.of("script", "inventory.py", "ran", false, "missing", why));
	}

	private static AgentSpec spec() {
		return new AgentSpec(new AgentSpecManifest("test-spec", "1.0.0"), null, null, List.of(), List.of(), List.of(),
				null);
	}

}
