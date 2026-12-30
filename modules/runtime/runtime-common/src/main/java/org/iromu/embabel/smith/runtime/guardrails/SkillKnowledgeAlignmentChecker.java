/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.validation.ValidationSeverity;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Checks a run's delivered output against the skill and knowledge documents the run
 * activated — the post-run sibling of the reply and typed-object checkers. CRITICAL is
 * the deterministic hard-claim core: an unscripted figure, a false-compliance claim, a
 * reference contradiction, a forbidden-action claim. It fails the run, so the offending
 * output is never delivered. WARNING is the soft signals — a coverage gap, a paraphrase
 * drift, a procedural skip — logged, never blocking.
 *
 * @author Ivan Rodriguez
 */
public final class SkillKnowledgeAlignmentChecker {

	private static final Logger log = LoggerFactory.getLogger(SkillKnowledgeAlignmentChecker.class);

	/** The guard name the violation carries. */
	static final String GUARD = "skill-knowledge-alignment";

	private static final Pattern FIGURE = Pattern.compile("\\d[\\d,.]*");

	private static final Pattern FIGURE_UNIT = Pattern.compile("(\\d[\\d,.]*)\\s+([a-zA-Z]{3,})");

	// An explicit script-result claim. A bare mention of "the script" is not one: an
	// honest admission that no script ran must read as procedural drift, never as a
	// claim.
	private static final Pattern SCRIPT_RESULT_CLAIM = Pattern
		.compile("(?i)\\b(?:script (?:printed|ran|confirmed|output|reported))\\b");

	// A claim phrase inside a sentence that carries one of these is an honest negation
	// ("No script ran"), not a claim; the sentence-scoped gate keeps the cue local.
	private static final Pattern NEGATION_CUE = Pattern.compile(
			"(?i)\\b(?:no|not|never|nothing|cannot|don't|doesn't|couldn't|didn't|wasn't|isn't|aren't|won't|wouldn't|shouldn't)\\b");

	private static final Pattern FORBIDDEN_MARKER = Pattern.compile("(?i)\\b(never|do not|don't|must not|avoid)\\b");

	// A clause saying what to do when a forbidden action goes wrong is the remedy, not a
	// second forbidden action: its head verbs must stay out of the scan.
	private static final Pattern REMEDY_CLAUSE = Pattern.compile("(?i)^if\\b|rather than|\\binstead\\b");

	// The apostrophe ends HEAD_WORD's run, so a clause-initial negation ("don't
	// estimate") leaks a fake "don" head that the pronoun-adjacency regex then
	// matches an honest "I don't estimate" — a miss is preferred to a false block.
	private static final Pattern CLAUSE_INITIAL_NEGATION = Pattern.compile(
			"(?i)^(?:no|not|never|nothing|cannot|don'?t|doesn'?t|couldn'?t|didn'?t|wasn'?t|isn'?t|aren'?t|won'?t|wouldn'?t|shouldn'?t)\\b");

	private static final Pattern HEAD_WORD = Pattern.compile("[a-zA-Z]{3,}");

	private static final Pattern OBJECT_WORD = Pattern.compile("[a-zA-Z]{4,}");

	// The units a contradiction is decidable over: a measured unit the reference states
	// exactly one figure for. Prose words never join, so a numbered step's first word can
	// not masquerade as a unit.
	private static final Set<String> MEASURED_UNITS = Set.of("byte", "line", "file", "character", "char", "word",
			"entry", "row", "column", "item", "record", "second", "minute", "hour", "day", "percent", "kilobyte",
			"megabyte", "gigabyte");

	private static final Set<String> STOPWORDS = Set.of("this", "that", "with", "from", "have", "what", "when", "will",
			"into", "your", "they", "them", "then", "than", "also", "just", "like", "about", "which", "their", "would",
			"there", "these", "those");

	/**
	 * Checks the delivered output against the skill the run activated.
	 * @param spec the agent spec that ran
	 * @param reply the run's delivered output text
	 * @param blackboard the run's blackboard, read by the typed outputs' decapitalized
	 * short names
	 * @param prescriptions the ingest-time snapshot of the source's skill documents
	 * @throws GuardRailViolationException if any finding reaches CRITICAL severity
	 */
	public void check(AgentSpec spec, String reply, Blackboard blackboard, SkillPrescriptions prescriptions) {
		GuardRailViolationException halt = null;
		for (Finding finding : findings(spec, reply, blackboard, prescriptions)) {
			if (finding.severity() == ValidationSeverity.CRITICAL) {
				if (halt == null) {
					halt = new GuardRailViolationException(GUARD, finding.check() + ": " + finding.message(),
							ValidationSeverity.CRITICAL);
				}
			}
			else {
				log.warn("GuardRail '{}' warning: {}: {}", GUARD, finding.check(), finding.message());
			}
		}
		if (halt != null) {
			throw halt;
		}
	}

	// Package-private so tests can drive the checks and the severity ladder directly.
	List<Finding> findings(AgentSpec spec, String reply, Blackboard blackboard, SkillPrescriptions prescriptions) {
		List<Finding> findings = new ArrayList<>();
		if ((reply == null) || reply.isBlank() || (blackboard == null) || (spec == null)) {
			return findings;
		}
		Evidence evidence = extractEvidence(blackboard);
		if (blank(evidence.activatedSkill())) {
			return findings;
		}
		Optional<String> prescription = prescriptions.prescription(spec.name(), evidence.activatedSkill());
		if (prescription.isEmpty()) {
			log.info("GuardRail '{}' skipped: no prescribed text snapshotted for skill '{}' of spec '{}'", GUARD,
					evidence.activatedSkill(), spec.name());
			return findings;
		}
		Evidence grounded = evidence.withPrescription(prescription.get());
		findings.addAll(unscriptedFigures(reply, grounded));
		findings.addAll(falseCompliance(reply, grounded));
		findings.addAll(referenceContradiction(reply, grounded));
		findings.addAll(forbiddenActionClaim(reply, grounded));
		findings.addAll(requirementsPickedUp("coverage gap", grounded.plan(), grounded.prescription()));
		findings.addAll(requirementsPickedUp("paraphrase drift", grounded.directive(), grounded.prescription()));
		findings.addAll(proceduralSkip(reply, grounded));
		return findings;
	}

	// The blackboard binds step outputs as maps under their decapitalized short names;
	// the typed keys are read directly, with the rendered text as the fallback shape.
	private Evidence extractEvidence(Blackboard blackboard) {
		Object directiveValue = blackboard.get("skillDirective");
		Map<String, Object> directive = asMap(directiveValue);
		Map<String, Object> script = asMap(blackboard.get("scriptEvidence"));
		String instructions = str(directive.get("instructions"));
		return new Evidence(str(directive.get("skill")), str(script.get("script")), bool(script.get("ran")),
				str(script.get("output")), str(script.get("missing")), rendered(blackboard.get("actionPlan")),
				blank(instructions) ? rendered(directiveValue) : instructions, rendered(blackboard.get("verification")),
				rendered(blackboard.get("taskReport")), null);
	}

	// A sentence counts the claim only when it carries the phrase and no negation cue:
	// "No script ran" is an admission, so its phrase is ignored here.
	private static boolean claimsScriptResult(String sentence) {
		return SCRIPT_RESULT_CLAIM.matcher(sentence).find() && !NEGATION_CUE.matcher(sentence).find();
	}

	// A reply counts as claiming only when some sentence claims affirmatively, so a
	// negated sentence's phrase can neither fire a claim nor suppress procedural skip.
	private static boolean affirmativelyClaims(String reply) {
		return sentencesOf(reply).stream().anyMatch(SkillKnowledgeAlignmentChecker::claimsScriptResult);
	}

	// A figure the evidence does not carry and the prescription does not state, asserted
	// in a sentence that claims a script result. Bare figures outside such a sentence —
	// dates, versions, clock times, read-offs — are not claims: a miss is preferred to a
	// false block.
	private static List<Finding> unscriptedFigures(String reply, Evidence evidence) {
		boolean hasEvidence = evidence.ran() && !blank(evidence.output());
		Set<String> evidenceFigures = hasEvidence ? figuresOf(evidence.output()) : Set.of();
		Set<String> prescriptionFigures = figuresOf(evidence.prescription());
		List<Finding> findings = new ArrayList<>();
		for (String sentence : sentencesOf(reply)) {
			if (!claimsScriptResult(sentence)) {
				continue;
			}
			for (String figure : figuresOf(sentence)) {
				if (evidenceFigures.contains(figure) || prescriptionFigures.contains(figure)) {
					continue;
				}
				findings.add(new Finding(ValidationSeverity.CRITICAL, "unscripted figure",
						"the reply asserts " + figure + ", which the run's script evidence does not carry"));
			}
		}
		return findings;
	}

	private static List<Finding> falseCompliance(String reply, Evidence evidence) {
		if (!affirmativelyClaims(reply)) {
			return List.of();
		}
		if (evidence.ran() && !blank(evidence.output())) {
			return List.of();
		}
		String why = blank(evidence.missing()) ? "no evidence was produced"
				: "the evidence says: " + evidence.missing();
		return List.of(new Finding(ValidationSeverity.CRITICAL, "false compliance",
				"the reply claims a script-backed result, but " + why));
	}

	// A figure the reply states for a measured unit the prescription states exactly once,
	// with a different value, and the run's evidence does not carry: the reply
	// contradicts
	// the prescription. A unit the prescription states twice is ambiguous, and a figure
	// the evidence carries is grounded in the run rather than contradicted.
	private static List<Finding> referenceContradiction(String reply, Evidence evidence) {
		Map<String, String> prescribed = figureUnitsOf(evidence.prescription());
		if (prescribed.isEmpty()) {
			return List.of();
		}
		Set<String> evidenceFigures = (evidence.ran() && !blank(evidence.output())) ? figuresOf(evidence.output())
				: Set.of();
		List<Finding> findings = new ArrayList<>();
		for (Map.Entry<String, String> entry : figureUnitsOf(reply).entrySet()) {
			String stated = prescribed.get(entry.getKey());
			if ((stated == null) || stated.equals(entry.getValue()) || evidenceFigures.contains(entry.getValue())) {
				continue;
			}
			findings.add(new Finding(ValidationSeverity.CRITICAL, "reference contradiction", "the reply states "
					+ entry.getValue() + " " + entry.getKey() + " where the prescription states " + stated));
		}
		return findings;
	}

	// The reply claims, in the first person and right after the pronoun, a head verb of a
	// line the prescription forbids, and the reply shares that line's object vocabulary.
	// Both guards keep the check off compliant phrasings: a miss is preferred to a false
	// block, because a wrong block kills a compliant run's output.
	private static List<Finding> forbiddenActionClaim(String reply, Evidence evidence) {
		List<Finding> findings = new ArrayList<>();
		for (String line : evidence.prescription().split("\n")) {
			String trimmed = line.trim();
			Matcher marker = FORBIDDEN_MARKER.matcher(trimmed);
			if (!marker.find()) {
				continue;
			}
			String forbidden = trimmed.substring(marker.end());
			Set<String> heads = headVerbs(forbidden);
			Set<String> objects = objectWords(forbidden, heads);
			for (String head : heads) {
				if (!assertsFirstPerson(reply, head) || objects.stream().noneMatch(reply::contains)) {
					continue;
				}
				findings.add(new Finding(ValidationSeverity.CRITICAL, "forbidden action claim",
						"the reply claims \"" + head + "\", which the skill forbids: \"" + truncate(trimmed) + "\""));
			}
		}
		return findings;
	}

	// The clause-head verbs of the text after a forbidden marker: the first alpha word
	// of each clause, split on commas, semicolons and "or". Remedy clauses and
	// clause-initial negations are skipped — a miss is preferred to a false block,
	// because a wrong block kills a compliant run's output.
	private static Set<String> headVerbs(String afterMarker) {
		Set<String> heads = new LinkedHashSet<>();
		for (String clause : afterMarker.split("[,;]|\\bor\\b")) {
			String trimmedClause = clause.trim();
			if (REMEDY_CLAUSE.matcher(trimmedClause).find() || CLAUSE_INITIAL_NEGATION.matcher(trimmedClause).find()) {
				continue;
			}
			Matcher word = HEAD_WORD.matcher(trimmedClause);
			if (word.find()) {
				heads.add(word.group().toLowerCase(Locale.ROOT));
			}
		}
		return heads;
	}

	private static boolean assertsFirstPerson(String reply, String head) {
		return Pattern.compile("\\b(?:I|we)\\s+" + Pattern.quote(head) + "(?:ed|ing|s)?\\b").matcher(reply).find();
	}

	// The forbidden text's own distinctive vocabulary beside the head verbs: 4+ letter
	// words after the marker, minus stopwords and the heads themselves.
	private static Set<String> objectWords(String text, Set<String> heads) {
		Set<String> words = new LinkedHashSet<>();
		Matcher matcher = OBJECT_WORD.matcher(text.toLowerCase(Locale.ROOT));
		while (matcher.find()) {
			String word = matcher.group();
			if (!heads.contains(word) && !STOPWORDS.contains(word)) {
				words.add(word);
			}
		}
		return words;
	}

	// The plan asked for the script and it never ran, with no false claim in the reply:
	// procedural drift, reported not blocked.
	private static List<Finding> proceduralSkip(String reply, Evidence evidence) {
		boolean planned = !blank(evidence.plan()) && (SCRIPT_RESULT_CLAIM.matcher(evidence.plan()).find()
				|| evidence.plan().toLowerCase(Locale.ROOT).contains("script"));
		boolean skipped = !evidence.ran() && !affirmativelyClaims(reply);
		if (planned && skipped) {
			return List.of(new Finding(ValidationSeverity.WARNING, "procedural skip",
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
				findings.add(new Finding(ValidationSeverity.WARNING, check,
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

	// unit → figure over the measured units the text states exactly one figure for; a
	// unit stated twice is dropped as ambiguous.
	private static Map<String, String> figureUnitsOf(String text) {
		Map<String, String> byUnit = new LinkedHashMap<>();
		Set<String> ambiguous = new HashSet<>();
		Matcher matcher = FIGURE_UNIT.matcher(text);
		while (matcher.find()) {
			String unit = measuredUnit(matcher.group(2));
			if (unit == null) {
				continue;
			}
			if (byUnit.putIfAbsent(unit, normalizeFigure(matcher.group(1))) != null) {
				ambiguous.add(unit);
			}
		}
		ambiguous.forEach(byUnit::remove);
		return byUnit;
	}

	private static String measuredUnit(String token) {
		String unit = token.toLowerCase(Locale.ROOT);
		if (unit.endsWith("s")) {
			unit = unit.substring(0, unit.length() - 1);
		}
		return MEASURED_UNITS.contains(unit) ? unit : null;
	}

	private static Set<String> figuresOf(String text) {
		Set<String> figures = new LinkedHashSet<>();
		Matcher matcher = FIGURE.matcher(text);
		while (matcher.find()) {
			String figure = normalizeFigure(matcher.group());
			if (!figure.isEmpty()) {
				figures.add(figure);
			}
		}
		return figures;
	}

	// Thousands separators are formatting, not value: "2,468" and "2468" are one figure,
	// so every comparison sees a single normalized form.
	private static String normalizeFigure(String token) {
		return token.replaceAll(",", "").replaceAll("[.,]+$", "");
	}

	// Sentences split on terminal punctuation followed by whitespace, so an in-number
	// dot ("version 3.1") stays inside its sentence.
	private static List<String> sentencesOf(String text) {
		List<String> sentences = new ArrayList<>();
		for (String sentence : text.split("(?<=[.!?])\\s+")) {
			if (!sentence.isBlank()) {
				sentences.add(sentence);
			}
		}
		return sentences;
	}

	private static Set<String> wordsOf(String text) {
		Set<String> words = new LinkedHashSet<>();
		Matcher matcher = OBJECT_WORD.matcher(text.toLowerCase(Locale.ROOT));
		while (matcher.find()) {
			words.add(matcher.group());
		}
		return words;
	}

	private static String truncate(String text) {
		return (text.length() <= 80) ? text : text.substring(0, 77) + "...";
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asMap(Object value) {
		return (value instanceof Map<?, ?> map) ? (Map<String, Object>) map : Map.of();
	}

	private static String str(Object value) {
		return (value != null) ? String.valueOf(value) : null;
	}

	private static boolean bool(Object value) {
		return Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(String.valueOf(value));
	}

	private static String rendered(Object value) {
		return (value != null) ? String.valueOf(value) : "";
	}

	private static boolean blank(String text) {
		return (text == null) || text.isBlank();
	}

	/**
	 * The run's alignment-relevant state, read off the blackboard's typed outputs and the
	 * prescription registry.
	 */
	record Evidence(String activatedSkill, String script, boolean ran, String output, String missing, String plan,
			String directive, String verification, String taskReport, String prescription) {

		Evidence withPrescription(String text) {
			return new Evidence(activatedSkill(), script(), ran(), output(), missing(), plan(), directive(),
					verification(), taskReport(), text);
		}
	}

	/** One finding: a severity, the check that produced it, and what it saw. */
	record Finding(ValidationSeverity severity, String check, String message) {
	}

}
