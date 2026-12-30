/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.ToolGroupDescription;
import org.iromu.embabel.smith.builder.core.AgentSpecGenerator;
import org.iromu.embabel.smith.builder.core.AgentSpecNormalizer;
import org.iromu.embabel.smith.builder.core.BuilderAgentSpecPaths;
import org.iromu.embabel.smith.builder.core.CompiledDraft;
import org.iromu.embabel.smith.builder.security.AgentSpecSecurityScanner;
import org.iromu.embabel.smith.builder.security.Finding;
import org.iromu.embabel.smith.builder.security.ScanReport;
import org.iromu.embabel.smith.builder.tools.AgentSpecValidationTool;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class AgenticAgentSpecGenerator implements AgentSpecGenerator {

	public static Path builderSpec() {
		return BuilderAgentSpecPaths.directory("builder-agentic-blueprint");
	}

	/**
	 * How many times a draft with findings sends the request again. Two is enough for a
	 * dangling type reference, which is one edit; a loop that kept re-asking until a
	 * model volunteered an answer would be a cost with no ceiling.
	 */
	static final int MAX_FORCING_ROUNDS = 2;

	private final InvokerFactory invokers;

	private final AgentPlatform platform;

	private final Path specDir;

	private final AgentSpecReader reader = new AgentSpecReader();

	private final ObjectMapper json = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	private final AgentSpecValidationTool validator = new AgentSpecValidationTool();

	private final AgentSpecSecurityScanner scanner = new AgentSpecSecurityScanner();

	private final String flowName;

	public AgenticAgentSpecGenerator(InvokerFactory invokers, AgentPlatform platform, Path specDir) {
		this(invokers, platform, specDir, "agentic");
	}

	AgenticAgentSpecGenerator(InvokerFactory invokers, AgentPlatform platform, Path specDir, String flowName) {
		this.invokers = invokers;
		this.platform = platform;
		this.specDir = specDir;
		this.flowName = flowName;
	}

	private String named(String detail) {
		return this.flowName + " flow: " + detail;
	}

	@Override
	public CompiledDraft generate(String description) {
		return generate(description, null);
	}

	@Override
	public CompiledDraft generate(String description, String model) {
		AgentSpec spec = readSpec();
		refuse(spec);
		AgentSpec drafted = null;
		List<String> findings = List.of();
		String request = description;
		for (int round = 0; round <= MAX_FORCING_ROUNDS; round++) {
			String answer = this.invokers.invokerFor(spec, model).invoke(request);
			if (answer == null || answer.isBlank()) {
				throw new IllegalStateException(named("the goal '" + goalName(spec) + "' of the spec '" + spec.name()
						+ "' produced no output," + " so there is no draft to check (the Java flow is not attempted)"));
			}
			drafted = parse(answer);
			findings = check(drafted);
			if (findings.isEmpty()) {
				return new CompiledDraft(drafted.name(), drafted, List.of());
			}
			request = withFindings(description, findings);
		}
		return new CompiledDraft(drafted.name(), drafted, findings);
	}

	List<String> check(AgentSpec drafted) {
		List<String> findings = new ArrayList<>();
		AgentSpecValidationTool.ValidationReport validation = this.validator.validateSpec(specText(drafted));
		validation.issues().forEach((issue) -> findings.add("validator " + issue.code() + ": " + issue.message()));
		ScanReport scan = this.scanner.scan(drafted);
		for (Finding finding : scan.findings()) {
			findings.add("security scan " + finding.severity() + " " + finding.category() + ": " + finding.message());
		}
		return List.copyOf(findings);
	}

	// An unresolvable group name deploys but silently no-ops, and TrustTierPolicy would
	// read it as a real declaration — so refuse before any model call.
	void refuse(AgentSpec spec) {
		List<String> available = this.platform.getToolGroupResolver()
			.availableToolGroups()
			.stream()
			.map(ToolGroupDescription::getRole)
			.toList();
		for (ActionStepSpec step : spec.steps()) {
			List<String> unreachable = step.toolGroups()
				.stream()
				.filter((declared) -> !available.contains(declared))
				.toList();
			if (!unreachable.isEmpty()) {
				throw new IllegalStateException(named("step '" + step.name() + "' of the spec '" + spec.name()
						+ "' declares the tool groups " + unreachable + ", which this platform cannot resolve. The"
						+ " resolvable roles are " + available
						+ "; a step that declares a name resolving to nothing would run and silently reach nothing,"
						+ " so the build is refused before any model call."));
			}
		}
	}

	// Findings are appended, not substituted, so the second call is the same task and not
	// a new one.
	static String withFindings(String description, List<String> findings) {
		StringBuilder request = new StringBuilder(description);
		request.append(System.lineSeparator())
			.append(System.lineSeparator())
			.append("Your draft was checked by the build, in Java, and it reported the following findings. Fix each"
					+ " one and return the whole spec again — the same spec document, corrected, not a patch and not"
					+ " an explanation:")
			.append(System.lineSeparator());
		findings.forEach((finding) -> request.append("- ").append(finding).append(System.lineSeparator()));
		return request.toString();
	}

	private AgentSpec readSpec() {
		try {
			return this.reader.read(this.specDir);
		}
		catch (IOException | RuntimeException ex) {
			throw new IllegalStateException(
					named("failed to load the builder spec at " + this.specDir + ": " + ex.getMessage()), ex);
		}
	}

	private AgentSpec parse(String answer) {
		AgentSpec drafted;
		try {
			drafted = this.json.readValue(AgentSpecNormalizer.extractJson(answer), AgentSpec.class);
		}
		catch (Exception ex) {
			throw new IllegalStateException(named("the spec's goal did not return valid agent spec JSON: "
					+ ex.getMessage() + "; it returned " + abbreviate(answer)), ex);
		}
		return AgentSpecNormalizer.normalize(drafted);
	}

	private String specText(AgentSpec drafted) {
		try {
			return this.json.writeValueAsString(drafted);
		}
		catch (Exception ex) {
			throw new IllegalStateException(named("the draft could not be handed to the validator: " + ex.getMessage()),
					ex);
		}
	}

	private static String goalName(AgentSpec spec) {
		return (spec.goal() != null) ? spec.goal().name() : "(no goal)";
	}

	private static String abbreviate(String answer) {
		return (answer.length() <= 200) ? answer : answer.substring(0, 200) + "...";
	}

}
