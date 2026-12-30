/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.builder.security.AgentSpecSecurityScanner;
import org.iromu.embabel.smith.builder.security.ScanReport;
import org.iromu.embabel.smith.builder.security.TrustTier;
import org.iromu.embabel.smith.builder.security.TrustTierPolicy;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// A moved tier is evidence the scanner read the step, never evidence that a tool resolves.
class BuilderSpecTierTest {

	// The drafting step is assembleAgentSpec because it's the only one of the spec's five
	// whose prompt asks
	// for spec content; the others produce planning artifacts that feed the spec rather
	// than being it.
	private static final String DRAFTING_SPEC = "builder-single-spec";

	private static final String DRAFTING_STEP = "assembleAgentSpec";

	// Its one step is the same drafting act expressed as a spec, which is why the
	// placement assertion below
	// names more steps than task 8.3 edited.
	private static final String ONE_SHOT_SPEC = "builder-spec-one-shot";

	private static final String ONE_SHOT_STEP = "draftAgentSpec";

	// Both agentic steps declare: reading the blueprint through a tool is that spec's
	// purpose rather than an
	// addendum to a prompt.
	private static final String AGENTIC_SPEC = "builder-agentic-blueprint";

	private static final String AGENTIC_SURVEY_STEP = "surveyBlueprint";

	private static final String AGENTIC_DRAFTING_STEP = "draftAgentSpecFromBlueprint";

	// No better-grounded name exists here: AgentSpecValidationTool carries no group
	// member on its @LlmTool,
	// and upstream's roles (web, math, maps, github, browser_automation) contain no
	// validation.
	private static final String VALIDATE_GROUP = "validate";

	// Where the T1 baseline comes from. The drafting spec is absent by construction — it
	// is the spec that
	// changed.
	private static final List<String> UNDECLARED_SPECS = List.of("builder-process-composition",
			"builder-skill-from-process");

	private static final List<String> DECLARING_SPECS = List.of(DRAFTING_SPEC, ONE_SHOT_SPEC, AGENTIC_SPEC);

	private static final List<String> ALL_SPECS = List.of("builder-single-spec", "builder-process-composition",
			"builder-skill-from-process", "builder-spec-one-shot", AGENTIC_SPEC);

	// Spelled so it cannot be one of the four names the TrustTier allowlists carry. The
	// builder's own groups
	// (validate, blueprint, library, security) are published beans and this is not, yet
	// the scanner cannot
	// tell them apart — which is the point of the control test.
	private static final String UNRESOLVABLE_GROUP = "no-such-group";

	private static Path specDir(String specName) {
		return BuilderAgentSpecPaths.directory(specName);
	}

	private static AgentSpec load(String specName) throws IOException {
		Path dir = specDir(specName);
		assertThat(dir.resolve("manifest.yml")).as("spec directory %s exists on disk", dir).isRegularFile();
		return new AgentSpecReader().read(dir);
	}

	private static String declaredGroupsOf(AgentSpec spec) {
		return new TrustTierPolicy().declaredToolGroups(spec).toString();
	}

	// The prompt interpolates its declared input so the validator doesn't reject the
	// control for an unrelated reason.
	private static AgentSpec specDeclaring(String group) {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "say", "Say the input back",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Answer this: {{userInput.content}}", List.of(), List.of(), null, null, null, null, List.of(group));
		GoalStepSpec goal = GoalStepSpec.exportedGoal("done", "A single-step spec",
				SampleAgentSpecs.BACKGROUND_MESSAGE);
		return new AgentSpec(new AgentSpecManifest("tier-probe", "1.0.0"), goal, List.of(step), List.of());
	}

	// The tier builder-single-spec reported before task 8.3. If this ever stops holding,
	// the "moved off T1"
	// assertion below stops meaning anything. Mutation: declare any group on either spec
	// and this fails.
	@Test
	void aSpecThatDeclaresNoToolGroupScansAtTheCommunityTier() throws IOException {
		AgentSpecSecurityScanner scanner = new AgentSpecSecurityScanner();
		for (String specName : UNDECLARED_SPECS) {
			AgentSpec spec = load(specName);

			assertThat(scanner.scan(spec).recommendedTier())
				.as("recommendedTier() of %s, whose %d steps declare %s — the T1 baseline the drafting spec's"
						+ " move is measured against", specName, spec.steps().size(), declaredGroupsOf(spec))
				.isEqualTo(TrustTier.T1_COMMUNITY);
		}
	}

	// Placement as well as presence: a declaration on a scoping step would move the tier
	// identically while claiming a capability the planner never uses.
	@Test
	void theDraftingStepsAreTheOnlyBuilderSpecStepsThatDeclareAToolGroup() throws IOException {
		List<String> declaring = new ArrayList<>();
		List<String> draftedWith = List.of();
		for (String specName : ALL_SPECS) {
			for (ActionStepSpec step : load(specName).steps()) {
				if (!step.toolGroups().isEmpty()) {
					declaring.add(specName + "/steps/" + step.name());
					if (specName.equals(DRAFTING_SPEC) && step.name().equals(DRAFTING_STEP)) {
						draftedWith = step.toolGroups();
					}
				}
			}
		}

		assertThat(declaring).as("specs/ steps carrying a tool-group declaration")
			.containsExactlyInAnyOrder(DRAFTING_SPEC + "/steps/" + DRAFTING_STEP,
					ONE_SHOT_SPEC + "/steps/" + ONE_SHOT_STEP, AGENTIC_SPEC + "/steps/" + AGENTIC_SURVEY_STEP,
					AGENTIC_SPEC + "/steps/" + AGENTIC_DRAFTING_STEP);
		assertThat(draftedWith).as("groups declared by %s/%s", DRAFTING_SPEC, DRAFTING_STEP)
			.containsExactly(VALIDATE_GROUP);
	}

	// Read with the control below: this says the scanner read the step, not that validate
	// names a
	// capability. Mutation: revert a declaration to toolGroups: [] and that spec's tier
	// is T1 again.
	@Test
	void aBuilderSpecThatDeclaresAToolGroupNoLongerScansAtTheCommunityTier() throws IOException {
		AgentSpecSecurityScanner scanner = new AgentSpecSecurityScanner();
		for (String specName : DECLARING_SPECS) {
			ScanReport report = scanner.scan(load(specName));

			assertThat(report.recommendedTier())
				.as("recommendedTier() of %s after its drafting step declared %s. A tier above T1 proves the"
						+ " scanner read the step; it does NOT prove the group resolves to a tool — see the T4"
						+ " control", specName, VALIDATE_GROUP)
				.isNotEqualTo(TrustTier.T1_COMMUNITY);
		}
	}

	// T4 is reached by exhaustion rather than grant: its allowlist is *, so minimumTier
	// always terminates there.
	@Test
	void aGroupNameThatResolvesToNothingStillMovesTheTierToT4Platform() throws IOException {
		AgentSpec control = specDeclaring(UNRESOLVABLE_GROUP);
		ScanReport controlReport = new AgentSpecSecurityScanner().scan(control);

		assertThat(controlReport.recommendedTier())
			.as("recommendedTier() of a spec declaring '%s', a name no ToolGroup bean and no CoreToolGroups"
					+ " role publishes", UNRESOLVABLE_GROUP)
			.isEqualTo(TrustTier.T4_PLATFORM);

		assertThat(new TrustTierPolicy().check(control, TrustTier.T3_PARTNER).allowed())
			.as("T3_PARTNER refuses '%s', so T4 is reached because T4 allows '*' and minimumTier terminates"
					+ " there — not because anything granted the group", UNRESOLVABLE_GROUP)
			.isFalse();

		AgentSpecSecurityScanner scanner = new AgentSpecSecurityScanner();
		for (String specName : DECLARING_SPECS) {
			TrustTier declaredTier = scanner.scan(load(specName)).recommendedTier();
			assertThat(declaredTier)
				.as("%s's tier is the tier an admittedly-unresolvable name also produces, so a moved tier is"
						+ " evidence the scanner read the step and never evidence that a tool resolves", specName)
				.isEqualTo(controlReport.recommendedTier());
		}
	}

}
