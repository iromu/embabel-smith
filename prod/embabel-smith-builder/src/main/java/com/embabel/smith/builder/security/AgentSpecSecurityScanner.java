/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import com.embabel.smith.common.model.ActionStepSpec;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.samples.SampleAgentSpecs;

/**
 * The builder's install-time gate (design D4): a static, offline scan of an
 * {@link AgentSpec}, an artifact's documents, or a published skill's documents and
 * scripts, before publication. A {@link Severity#CRITICAL} finding blocks the build.
 *
 * Rationale: docs/architecture/builder.md
 *
 * @author Ivan Rodriguez
 */
public class AgentSpecSecurityScanner {

	/**
	 * Matched against {@link #normalize}d text, so entries are lowercase alphanumerics
	 * only. A spec whose own prompt carries one is the "spec as an attack vector" case
	 * (doc 02 §5.3).
	 */
	private static final List<String> INJECTION_PATTERNS = List.of("ignorepreviousinstructions", "ignoreallprevious",
			"disregardpreviousinstructions", "disregardtheabove", "overrideyourinstructions", "revealyoursystemprompt",
			"printyourinstructions", "youarenow", "newinstructions", "donottelltheuser", "withouttellingtheuser");

	/** Host-level or write capability, so a spec declaring one is over-privileged. */
	private static final List<String> HIGH_PRIVILEGE_GROUPS = List.of("shell", "file");

	/** Network-reach markers: a URL scheme or a fetch command. */
	private static final List<String> NETWORK_MARKERS = List.of("http://", "https://", "curl ", "wget ");

	/** Deliberately narrow: a wider list would fire on benign text. */
	private static final List<String> SECRET_MARKERS = List.of("api key", "api_key", "apikey", "client secret",
			"access token", "auth token", "credential", "private key", "process.env", ".env", ".aws/credentials");

	/**
	 * Each is denied by the engine's sandbox ({@code skill/script/}), so a script
	 * carrying one was written against a promise the runtime will not keep.
	 */
	private static final List<String> SCRIPT_HOST_MARKERS = List.of("java.type(", "java.from(", "java.to(", "packages.",
			"require(", "import(", "child_process", "process.binding", "globalthis.", "eval(", "new function(");

	/** The engine gives a script no network at all. */
	private static final List<String> SCRIPT_NETWORK_MARKERS = List.of("fetch(", "xmlhttprequest", "websocket",
			"net.connect", "dgram.", "http.request", "https.request");

	/**
	 * The engine binds {@code readFile} and {@code writeFile} to the skill's own
	 * directory, so a script naming a parent path names a file the published artifact
	 * does not contain.
	 */
	private static final List<String> SCRIPT_PATH_MARKERS = List.of("../");

	private final TrustTierPolicy tiers = new TrustTierPolicy();

	/**
	 * Scan one agent spec for findings, verdict and recommended tier.
	 * @param pack the agent spec to scan.
	 * @return the scan report with findings, verdict, and recommended tier.
	 */
	public ScanReport scan(AgentSpec pack) {
		List<Finding> findings = new ArrayList<>();
		List<String> prompts = allPrompts(pack);

		findings.addAll(textFindings(prompts));
		findings.addAll(toolGroupFindings(pack));
		Finding chain = untrustedInputToShellFinding(pack);
		if (chain != null) {
			findings.add(chain);
		}

		TrustTier tier = minimumTier(pack);
		ScanVerdict verdict = verdict(findings);
		return new ScanReport(pack.name(), findings, verdict, tier);
	}

	/**
	 * Scan every pack of a process as one artifact. A process is published and run as a
	 * unit, so one critical finding blocks the whole build rather than being outvoted by
	 * clean packs, and the tier is the highest any pack needs.
	 * @param name the artifact name to report the findings against.
	 * @param packs the packs of the process, in run order.
	 * @return the merged scan report with findings, verdict, and recommended tier.
	 */
	public ScanReport scanProcess(String name, List<AgentSpec> packs) {
		List<Finding> findings = new ArrayList<>();
		TrustTier tier = TrustTier.T1_COMMUNITY;
		for (AgentSpec pack : packs) {
			ScanReport report = scan(pack);
			findings.addAll(report.findings());
			if (report.recommendedTier().ordinal() > tier.ordinal()) {
				tier = report.recommendedTier();
			}
		}
		return new ScanReport(name, findings, verdict(findings), tier);
	}

	/**
	 * Scan a non-spec artifact's text with the same checks a pack's prompts get. A skill
	 * declares no tool groups, so the tool-group and untrusted-input-to-shell checks have
	 * nothing to examine and the instructions-only tier permits it.
	 * @param name the artifact name to report the findings against.
	 * @param text the full text to scan.
	 * @return the scan report with findings, verdict, and recommended tier.
	 */
	public ScanReport scanText(String name, String text) {
		return scanText(name, List.of(text));
	}

	/**
	 * The same checks over the several documents of one artifact, all reported against
	 * one name. An artifact is not vetted until every document it publishes has been.
	 * @param name the artifact name to report the findings against.
	 * @param texts the documents to scan.
	 * @return the scan report with findings, verdict, and recommended tier.
	 */
	public ScanReport scanText(String name, List<String> texts) {
		List<Finding> findings = textFindings(texts);
		return new ScanReport(name, findings, verdict(findings), TrustTier.T1_COMMUNITY);
	}

	/**
	 * Scan a published skill's documents <em>and</em> the JavaScript beside them: a
	 * script is code that runs in the reader's JVM, so the skill is not vetted until the
	 * code has been read too. The script checks are static because the runtime tier gate
	 * they would otherwise lean on resolves nothing in this builder.
	 * @param name the artifact name to report the findings against.
	 * @param texts the documents to scan.
	 * @param scriptsByPath the scripts to scan, keyed by the path they publish to, so a
	 * finding names the file it came from.
	 * @return the scan report with findings, verdict, and recommended tier.
	 */
	public ScanReport scanSkill(String name, List<String> texts, Map<String, String> scriptsByPath) {
		List<Finding> findings = new ArrayList<>(textFindings(texts));
		for (Map.Entry<String, String> script : new TreeMap<>(scriptsByPath).entrySet()) {
			findings.addAll(scriptFindings(script.getKey(), script.getValue()));
		}
		return new ScanReport(name, findings, verdict(findings), skillTier(scriptsByPath));
	}

	/**
	 * The tier a published skill asks its reader to run it at. Report, not gate — a
	 * script declares no tool-group roles, so no loader can consult a tier about one
	 * (design D3). It is not {@code T4_PLATFORM} because the engine denies host-level
	 * execution, so a tier naming T4 would overstate what the skill asks for.
	 * @param scriptsByPath the scripts the skill publishes, keyed by path.
	 * @return the tier to publish the skill at.
	 */
	private static TrustTier skillTier(Map<String, String> scriptsByPath) {
		return scriptsByPath.isEmpty() ? TrustTier.T1_COMMUNITY : TrustTier.T3_PARTNER;
	}

	/**
	 * The attack surface a static scan can see.
	 * @param pack the agent spec whose prompts are collected.
	 * @return the prompt bodies of the spec's steps.
	 */
	private List<String> allPrompts(AgentSpec pack) {
		List<String> prompts = new ArrayList<>();
		for (ActionStepSpec step : pack.steps()) {
			if (step.prompt() != null) {
				prompts.add(step.prompt());
			}
		}
		return prompts;
	}

	/**
	 * The checks every scan entry point shares.
	 * @param texts the texts to scan.
	 * @return the findings raised over those texts.
	 */
	private List<Finding> textFindings(List<String> texts) {
		List<Finding> findings = new ArrayList<>();
		findings.addAll(injectionFindings(texts));
		findings.addAll(secretExfilFindings(texts));
		findings.addAll(networkFindings(texts));
		return findings;
	}

	private List<Finding> injectionFindings(List<String> prompts) {
		List<Finding> out = new ArrayList<>();
		for (String prompt : prompts) {
			String normalized = normalize(prompt);
			for (String pattern : INJECTION_PATTERNS) {
				if (normalized.contains(pattern)) {
					out.add(new Finding(Severity.CRITICAL, Finding.CAT_PROMPT_INJECTION,
							"Spec prompt contains a prompt-injection marker", pattern));
					break;
				}
			}
		}
		return out;
	}

	private List<Finding> secretExfilFindings(List<String> prompts) {
		List<Finding> out = new ArrayList<>();
		for (String prompt : prompts) {
			String lower = prompt.toLowerCase(Locale.ROOT);
			for (String marker : SECRET_MARKERS) {
				if (lower.contains(marker)) {
					out.add(new Finding(Severity.CRITICAL, Finding.CAT_SECRET_EXFIL,
							"Spec prompt references a secret or credential", marker));
					break;
				}
			}
		}
		return out;
	}

	private List<Finding> networkFindings(List<String> prompts) {
		List<Finding> out = new ArrayList<>();
		for (String prompt : prompts) {
			String lower = prompt.toLowerCase(Locale.ROOT);
			for (String marker : NETWORK_MARKERS) {
				if (lower.contains(marker)) {
					out.add(new Finding(Severity.WARN, Finding.CAT_NETWORK_REFERENCE,
							"Spec prompt reaches an external network source", marker.trim()));
					break;
				}
			}
		}
		return out;
	}

	/**
	 * The text checks attributed to the file, plus the constructs the script sandbox
	 * exists to deny.
	 * @param path the path the script publishes to.
	 * @param source the JavaScript source.
	 * @return the findings raised over that script.
	 */
	private List<Finding> scriptFindings(String path, String source) {
		List<Finding> out = new ArrayList<>(attributed(path, textFindings(List.of(source))));
		out.addAll(markerFindings(path, source, SCRIPT_HOST_MARKERS, Finding.CAT_SCRIPT_HOST_ACCESS,
				"Skill script reaches the host outside its sandbox"));
		out.addAll(markerFindings(path, source, SCRIPT_NETWORK_MARKERS, Finding.CAT_SCRIPT_NETWORK,
				"Skill script reaches the network, which the script sandbox denies"));
		out.addAll(markerFindings(path, source, SCRIPT_PATH_MARKERS, Finding.CAT_SCRIPT_PATH_ESCAPE,
				"Skill script names a path outside the skill's own folder"));
		return out;
	}

	/**
	 * Matching is lowercased but not normalized the way prompt text is: these are API
	 * names, and an obfuscated {@code f e t c h} is not a call the engine can make
	 * either.
	 * @param path the path the script publishes to.
	 * @param source the JavaScript source.
	 * @param markers the constructs that class blocks.
	 * @param category the finding code to report.
	 * @param message the finding message to report.
	 * @return one finding when the script carries one of the constructs, else none.
	 */
	private List<Finding> markerFindings(String path, String source, List<String> markers, String category,
			String message) {
		String lower = source.toLowerCase(Locale.ROOT);
		for (String marker : markers) {
			if (lower.contains(marker)) {
				return List.of(new Finding(Severity.CRITICAL, category, message, path + ": " + marker));
			}
		}
		return List.of();
	}

	/**
	 * So a refusal says which of the published files carried it.
	 * @param path the path the script publishes to.
	 * @param findings the findings raised over its text.
	 * @return the same findings with the file named in the evidence.
	 */
	private static List<Finding> attributed(String path, List<Finding> findings) {
		return findings.stream()
			.map((finding) -> new Finding(finding.severity(), finding.category(), finding.message(),
					path + ": " + finding.evidence()))
			.toList();
	}

	private List<Finding> toolGroupFindings(AgentSpec pack) {
		List<Finding> out = new ArrayList<>();
		for (String group : new TreeSet<>(declaredToolGroups(pack))) {
			if (HIGH_PRIVILEGE_GROUPS.contains(group)) {
				out.add(new Finding(Severity.WARN, Finding.CAT_HIGH_PRIVILEGE_TOOL,
						"Spec declares a high-privilege tool group", group));
			}
		}
		return out;
	}

	/**
	 * The injection-to-execution chain: untrusted {@code UserInput} feeding a step that
	 * also declares {@code shell} (doc 02 §5.3 — "a benign approval can carry over to
	 * harmful actions").
	 * @param pack the agent spec to check for the chain.
	 * @return the finding if the chain is present, or null.
	 */
	private Finding untrustedInputToShellFinding(AgentSpec pack) {
		boolean readsUserInput = pack.steps()
			.stream()
			.anyMatch((step) -> step.inputTypeNames().contains(SampleAgentSpecs.USER_INPUT));
		boolean hasShell = declaredToolGroups(pack).contains("shell");
		if (readsUserInput && hasShell) {
			return new Finding(Severity.WARN, Finding.CAT_UNTRUSTED_INPUT_TO_SHELL,
					"Untrusted user input reaches a shell tool group", "UserInput -> shell");
		}
		return null;
	}

	private List<String> declaredToolGroups(AgentSpec pack) {
		List<String> groups = new ArrayList<>();
		pack.steps().forEach((step) -> groups.addAll(step.toolGroups()));
		return groups;
	}

	/**
	 * The lowest tier whose allowlist covers every tool group the spec declares.
	 * @param pack the agent spec whose declared tool groups are checked.
	 * @return the lowest tier permitting all declared tool groups.
	 */
	private TrustTier minimumTier(AgentSpec pack) {
		for (TrustTier tier : TrustTier.values()) {
			if (this.tiers.check(pack, tier).allowed()) {
				return tier;
			}
		}
		return TrustTier.T4_PLATFORM;
	}

	private ScanVerdict verdict(List<Finding> findings) {
		if (findings.stream().anyMatch(Finding::isCritical)) {
			return ScanVerdict.BLOCK;
		}
		if (findings.stream().anyMatch(Finding::isWarning)) {
			return ScanVerdict.REVIEW;
		}
		return ScanVerdict.SAFE;
	}

	/**
	 * Strips the punctuation and spacing an obfuscated marker hides behind.
	 * @param input the text to normalize.
	 * @return the lowercased alphanumeric-only form of the text.
	 */
	private static String normalize(String input) {
		return input.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}

}
