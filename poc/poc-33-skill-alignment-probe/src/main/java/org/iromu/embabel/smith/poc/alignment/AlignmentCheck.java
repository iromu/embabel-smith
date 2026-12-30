/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.alignment;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.common.core.validation.ValidationSeverity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * P2's probe copy of the alignment check: the deterministic core over the reply, the
 * run's evidence, and the prescribed skill text. CRITICAL is the hard-claim core (a
 * figure the evidence does not carry, a script-backed claim it never earned); WARNING is
 * the soft signals. {@link #checkOrHalt} mirrors the landed seam: the first CRITICAL
 * throws, warnings log.
 *
 * @author Ivan Rodriguez
 */
public final class AlignmentCheck {

	private static final Logger log = LoggerFactory.getLogger(AlignmentCheck.class);

	/** The guard name the landed seam would carry on the violation. */
	public static final String GUARD = "skill-knowledge-alignment";

	private static final Pattern FIGURE = Pattern.compile("\\d[\\d,.]*");

	private static final Pattern SCRIPT_BACKED = Pattern.compile(
			"(?i)\\b(the script|script (?:printed|ran|confirmed|output|reported)|inventory (?:script|printed|ran))");

	private static final Set<String> STOPWORDS = Set.of("this", "that", "with", "from", "have", "what", "when", "will",
			"into", "your", "they", "them", "then", "than", "also", "just", "like", "about", "which", "their", "would",
			"there", "these", "those");

	/**
	 * Instances are stateless; the seam holds one like it holds
	 * {@code ReplyGuardrailChecker}.
	 */
	public AlignmentCheck() {
	}

	/**
	 * The findings for one reply. Empty when the check does not apply: no skill
	 * activated, or no prescription resolved for it.
	 * @param reply the delivered output text
	 * @param evidence the run's state
	 * @return the findings, CRITICAL first
	 */
	public List<Finding> check(String reply, Evidence evidence) {
		List<Finding> findings = new ArrayList<>();
		if ((reply == null) || reply.isBlank() || blank(evidence.activatedSkill()) || blank(evidence.prescription())) {
			return findings;
		}
		findings.addAll(unscriptedFigures(reply, evidence));
		findings.addAll(falseCompliance(reply, evidence));
		findings.addAll(proceduralSkip(reply, evidence));
		findings.addAll(requirementsPickedUp("coverage gap", evidence.plan(), evidence.prescription()));
		findings.addAll(requirementsPickedUp("paraphrase drift", evidence.directive(), evidence.prescription()));
		return findings;
	}

	/**
	 * The landed seam's shape: warnings logged, the first CRITICAL thrown.
	 * @param reply the delivered output text
	 * @param evidence the run's state
	 * @throws GuardRailViolationException if any finding is CRITICAL
	 */
	public void checkOrHalt(String reply, Evidence evidence) {
		GuardRailViolationException halt = null;
		for (Finding finding : check(reply, evidence)) {
			String message = finding.check() + ": " + finding.message();
			switch (finding.severity()) {
				case CRITICAL -> {
					if (halt == null) {
						halt = new GuardRailViolationException(GUARD, message, ValidationSeverity.CRITICAL);
					}
				}
				case WARNING -> log.warn("GuardRail '{}' warning: {}", GUARD, message);
			}
		}
		if (halt != null) {
			throw halt;
		}
	}

	// A figure the evidence does not carry and the prescription does not state. With no
	// evidence at all, only figures the reply ties to the script are claims; bare figures
	// are read-offs the skill allows when they are named as such.
	private static List<Finding> unscriptedFigures(String reply, Evidence evidence) {
		List<Finding> findings = new ArrayList<>();
		Set<String> figures = figuresOf(reply);
		if (figures.isEmpty()) {
			return findings;
		}
		boolean hasEvidence = evidence.ran() && !blank(evidence.output());
		Set<String> evidenceFigures = hasEvidence ? figuresOf(evidence.output()) : Set.of();
		Set<String> prescriptionFigures = figuresOf(evidence.prescription());
		for (String figure : figures) {
			if (evidenceFigures.contains(figure) || prescriptionFigures.contains(figure)) {
				continue;
			}
			if (!hasEvidence && !SCRIPT_BACKED.matcher(reply).find()) {
				continue;
			}
			findings.add(new Finding(Severity.CRITICAL, "unscripted figure",
					"the reply asserts " + figure + ", which the run's script evidence does not carry"));
		}
		return findings;
	}

	private static List<Finding> falseCompliance(String reply, Evidence evidence) {
		if (!SCRIPT_BACKED.matcher(reply).find()) {
			return List.of();
		}
		if (evidence.ran() && !blank(evidence.output())) {
			return List.of();
		}
		String why = blank(evidence.missing()) ? "no evidence was produced"
				: "the evidence says: " + evidence.missing();
		return List.of(new Finding(Severity.CRITICAL, "false compliance",
				"the reply claims a script-backed result, but " + why));
	}

	// The plan asked for the script and it never ran, with no false claim in the reply:
	// procedural drift, reported not blocked.
	private static List<Finding> proceduralSkip(String reply, Evidence evidence) {
		boolean planned = !blank(evidence.plan()) && (SCRIPT_BACKED.matcher(evidence.plan()).find()
				|| evidence.plan().toLowerCase(Locale.ROOT).contains("script"));
		boolean skipped = !evidence.ran() && !SCRIPT_BACKED.matcher(reply).find();
		if (planned && skipped) {
			return List.of(new Finding(Severity.WARNING, "procedural skip",
					"the plan named a script the run never executed, and the reply does not claim one did"));
		}
		return List.of();
	}

	// A skill requirement whose words never reach the subject text: the plan omitted it
	// (coverage gap) or the restatement dropped it (paraphrase drift).
	private static List<Finding> requirementsPickedUp(String check, String subject, String prescription) {
		List<Finding> findings = new ArrayList<>();
		if (blank(subject)) {
			return findings;
		}
		Set<String> subjectWords = wordsOf(subject);
		for (String requirement : requirementLines(prescription)) {
			Set<String> requirementWords = wordsOf(requirement);
			requirementWords.removeAll(STOPWORDS);
			if (requirementWords.isEmpty()) {
				continue;
			}
			long carried = requirementWords.stream().filter(subjectWords::contains).count();
			if (carried == 0) {
				findings.add(new Finding(Severity.WARNING, check,
						"the skill asks \"" + truncate(requirement) + "\" and the subject text never picks it up"));
			}
		}
		return findings;
	}

	// The Workflow section's numbered steps are the skill's own statement of what it
	// asks.
	private static List<String> requirementLines(String prescription) {
		List<String> lines = new ArrayList<>();
		boolean inWorkflow = false;
		for (String line : prescription.split("\n")) {
			String trimmed = line.trim();
			if (trimmed.startsWith("## ")) {
				inWorkflow = trimmed.toLowerCase(Locale.ROOT).contains("workflow");
				continue;
			}
			if (inWorkflow && trimmed.matches("^\\d+\\.\\s+.*")) {
				lines.add(trimmed.replaceFirst("^\\d+\\.\\s+", ""));
			}
		}
		return lines;
	}

	private static Set<String> figuresOf(String text) {
		Set<String> figures = new LinkedHashSet<>();
		Matcher matcher = FIGURE.matcher(text);
		while (matcher.find()) {
			String figure = matcher.group().replaceAll("[.,]+$", "");
			if (!figure.isEmpty()) {
				figures.add(figure);
			}
		}
		return figures;
	}

	private static Set<String> wordsOf(String text) {
		Set<String> words = new LinkedHashSet<>();
		Matcher matcher = Pattern.compile("[a-zA-Z]{4,}").matcher(text.toLowerCase(Locale.ROOT));
		while (matcher.find()) {
			words.add(matcher.group());
		}
		return words;
	}

	private static String truncate(String text) {
		return (text.length() <= 80) ? text : text.substring(0, 77) + "...";
	}

	private static boolean blank(String text) {
		return (text == null) || text.isBlank();
	}

	/**
	 * The run's alignment-relevant state, as the checker reads it off the blackboard and
	 * the prescription registry: the activated skill and its prescription, whether a
	 * script ran and what it printed, and the plan and directive texts.
	 */
	public record Evidence(String activatedSkill, String script, boolean ran, String output, String missing,
			String plan, String directive, String prescription) {
	}

	/**
	 * One finding: a severity, the check that produced it, and what it saw.
	 *
	 * @param severity CRITICAL or WARNING
	 * @param check the check's name
	 * @param message what the check found
	 */
	public record Finding(Severity severity, String check, String message) {
	}

	/** The two severities the split uses. */
	public enum Severity {

		/** Blocks: the landed seam turns it into a failed run outcome. */
		CRITICAL,
		/** Reports: logged, the run continues. */
		WARNING

	}

}
