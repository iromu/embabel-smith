/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.agent.core.Action;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.Goal;
import com.embabel.agent.core.IoBinding;
import com.embabel.agent.core.ToolGroupRequirement;
import com.embabel.agent.core.ToolGroupResolution;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.plan.common.condition.ConditionDetermination;
import com.sun.net.httpserver.HttpServer;
import org.iromu.embabel.smith.runtime.TestSpecs;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.iromu.embabel.smith.tools.coding.CodingToolsBootReport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Offline tests of the runtime core against a real (model-less) platform. The model
 * endpoint is a local HTTP server that answers 404: the OpenAI SDK fails fast on 4xx (no
 * retry backoff), and none of these scenarios executes an action body successfully.
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_API_KEY=test", "OPENAI_CUSTOM_MODELS=test-model",
		"embabel.models.default-llm=test-model",
		// Action execution retries failures (ActionQos default: 5 attempts, 10s backoff
		// x5);
		// the fake 404 endpoint must fail fast instead.
		"embabel.agent.platform.action-qos.default.max-attempts=1" })
class RuntimeCoreIT {

	/** Serves 404 on a random port so model calls fail fast without SDK retry backoff. */
	private static volatile HttpServer fakeEndpoint;

	/**
	 * Lazily started on first access — the dynamic property source resolves
	 * before @BeforeAll.
	 */
	private static synchronized HttpServer fakeEndpoint() throws IOException {
		if (fakeEndpoint == null) {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				byte[] body = "not found".getBytes();
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(404, body.length);
				try (OutputStream os = exchange.getResponseBody()) {
					os.write(body);
				}
			});
			server.start();
			fakeEndpoint = server;
		}
		return fakeEndpoint;
	}

	@AfterAll
	static void stopFakeEndpoint() throws IOException {
		if (fakeEndpoint != null) {
			fakeEndpoint.stop(0);
		}
	}

	/** Points the model endpoint at the fake server, overriding any ambient endpoint. */
	@DynamicPropertySource
	static void fakeEndpointUrl(DynamicPropertyRegistry registry) {
		registry.add("OPENAI_CUSTOM_BASE_URL", () -> {
			try {
				return "http://127.0.0.1:" + fakeEndpoint().getAddress().getPort() + "/v1";
			}
			catch (IOException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	@Autowired
	private AgentPlatform platform;

	private RuntimeCore core() {
		return new RuntimeCore(platform);
	}

	/** Stamps a spec's lifecycle state into the sidecar the runtime reads at ingest. */
	private static void stamp(Path specDir, String state) throws IOException {
		Files.writeString(specDir.resolve(LifecycleSidecar.FILE_NAME),
				"contentHash: 0be2d86f\nbaselinePassRate: 1.0\nstate: " + state + "\nupdatedAt: now\n");
	}

	@Test
	void multiSpecIngestDeploysAllGoalsAndResolvesTheGoalSpec(@TempDir Path tmp) throws Exception {
		ResolvedSpecSource resolved = TestSpecs.resolve(TestSpecs.library(tmp, "extract", "explain"));

		IngestedSource ingested = core().ingest(resolved);

		assertThat(ingested.goalNames()).containsExactlyInAnyOrder("briefDone", "explainDone");
		assertThat(ingested.specForGoal("explainDone").name()).isEqualTo("explain");
		assertThat(ingested.specForGoal("briefDone").name()).isEqualTo("extract");
	}

	@Test
	void ingestDeploysAGoalCarryingItsExportDeclaration(@TempDir Path tmp) throws Exception {
		ResolvedSpecSource resolved = declaredExportSpec(tmp);

		IngestedSource ingested = core().ingest(resolved);

		Goal goal = ingested.agent()
			.getGoals()
			.stream()
			.filter((candidate) -> "performResearch".equals(candidate.getName()))
			.findFirst()
			.orElseThrow(() -> new IllegalStateException("the declared goal was not deployed; goals: "
					+ ingested.agent().getGoals().stream().map(Goal::getName).toList()));
		assertThat(goal.getExport().getName()).isEqualTo("researchTool");
		assertThat(goal.getExport().getRemote()).isTrue();
		assertThat(goal.getExport().getLocal()).isTrue();
		assertThat(goal.getExport().getStartingInputTypes()).contains(UserInput.class);
		// The input binding stays the output-derived entry: a declared starting type
		// bound there would become a goal precondition and short-circuit the plan.
		assertThat(String.valueOf(goal.getInputs())).contains("backgroundMessage");
	}

	@Test
	void theConfiguredSkillsFolderIsScannedAndNamedAtIngest(@TempDir Path tmp) throws Exception {
		Path skills = Files.createDirectories(tmp.resolve("runtime-skills/counter"));
		Files.writeString(skills.resolve("SKILL.md"),
				"---\nname: counter\ndescription: A skill for the test\n---\n\nRead these paths.\n");

		IngestedSource ingested = new RuntimeCore(platform, null, null, tmp.resolve("runtime-skills").toString())
			.ingest(TestSpecs.resolve(TestSpecs.library(tmp, "extract")));

		assertThat(ingested.report().lines()).anyMatch((line) -> line.startsWith("runtime skills: 1 carried by")
				&& line.contains("counter") && line.contains("offered to every step of every agent"));
	}

	@Test
	void everyStepOfEveryIngestedAgentIsAttachedToTheRuntimeFolder(@TempDir Path tmp) throws Exception {
		Path skills = Files.createDirectories(tmp.resolve("runtime-skills/counter"));
		Files.writeString(skills.resolve("SKILL.md"),
				"---\nname: counter\ndescription: A skill for the test\n---\n\nRead these paths.\n");

		IngestedSource ingested = new RuntimeCore(platform, null, null, tmp.resolve("runtime-skills").toString())
			.ingest(TestSpecs.resolve(TestSpecs.library(tmp, "extract", "explain")));

		// Neither step declares a reference, so the folder is the only thing either is
		// offered — the "every step of every agent" half, through the real ingest path.
		assertThat(ingested.report().lines()).contains("extractTopic -> [runtime-skills]",
				"writeExplainer -> [runtime-skills]");
	}

	@Test
	void combinedTypesDeduplicateTheSharedIntermediate() throws Exception {
		List<DomainType> types = core().combinedTypes(List.of(TestSpecs.read("extract"), TestSpecs.read("explain")));

		assertThat(types).extracting(DomainType::getName)
			.containsExactlyInAnyOrder("com.embabel.agent.domain.io.UserInput",
					"com.embabel.agent.spec.model.BackgroundMessage", "TopicBrief");
	}

	@Test
	void aDuplicateGoalNameFailsAtIngestNamingBothSpecs(@TempDir Path tmp) throws Exception {
		ResolvedSpecSource resolved = TestSpecs.resolve(TestSpecs.library(tmp, "dup-a", "dup-b"));

		assertThatThrownBy(() -> core().ingest(resolved)).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("duplicate goal name 'sameGoal'")
			.hasMessageContaining("dup-a")
			.hasMessageContaining("dup-b");
	}

	@Test
	void aRetiredSpecIsNotDeployedAndIsNamedAsExcluded(@TempDir Path tmp) throws Exception {
		Path library = TestSpecs.library(tmp, "extract", "explain");
		stamp(library.resolve("explain"), "RETIRED");

		IngestedSource ingested = core().ingest(TestSpecs.resolve(library));

		assertThat(ingested.goalNames()).containsExactly("briefDone");
		assertThat(ingested.specs()).extracting(AgentSpec::name).containsExactly("extract");
		assertThat(ingested.excluded()).extracting(IngestedSource.ExcludedSpec::name).containsExactly("explain");
	}

	@Test
	void aSourceWhoseOnlySpecIsRetiredFailsAsAnEmptySourceNamingIt(@TempDir Path tmp) throws Exception {
		Path library = TestSpecs.library(tmp, "explain");
		stamp(library.resolve("explain"), "RETIRED");

		assertThatThrownBy(() -> core().ingest(TestSpecs.resolve(library))).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("contains no agent specs")
			.hasMessageContaining("explain");
	}

	@Test
	void aRetiredTwinIsNotReportedAsADuplicateGoalCollision(@TempDir Path tmp) throws Exception {
		Path library = TestSpecs.library(tmp, "dup-a", "dup-b");
		stamp(library.resolve("dup-b"), "RETIRED");

		IngestedSource ingested = core().ingest(TestSpecs.resolve(library));

		assertThat(ingested.goalNames()).containsExactly("sameGoal");
		assertThat(ingested.specs()).extracting(AgentSpec::name).containsExactly("dup-a");
		assertThat(ingested.excluded()).extracting(IngestedSource.ExcludedSpec::name).containsExactly("dup-b");
	}

	@Test
	void aGoalOnlyARetiredSpecExportsIsALifecycleBlockNotAGoalNotFound(@TempDir Path tmp) throws Exception {
		Path library = TestSpecs.library(tmp, "extract", "explain");
		stamp(library.resolve("explain"), "RETIRED");
		IngestedSource ingested = core().ingest(TestSpecs.resolve(library));

		assertThatThrownBy(() -> core().run(ingested, "explainDone", "input", null, TrustTier.STANDARD))
			.isInstanceOf(LifecycleBlockedException.class)
			.hasMessageContaining("Run blocked by lifecycle state")
			.hasMessageContaining("'explain'")
			.hasMessageNotContaining("No goal named");
	}

	@Test
	void theLifecycleBlockMessagePrefixIsTheStringTheBuilderMatches() {
		// The improvement loop now lives in the builder and matches this message by
		// prefix rather than catching the type, so the literal is a contract across a
		// module edge with no dependency between the two.
		// Detector.LIFECYCLE_BLOCK_PREFIX is the builder's half of the pin; naming
		// the literal here is the runtime's half.
		assertThat(new LifecycleBlockedException("explain", "explainDone").getMessage())
			.startsWith(LifecycleBlockedException.PREFIX);
		assertThat(LifecycleBlockedException.PREFIX).isEqualTo("Run blocked by lifecycle state");
	}

	@Test
	void aLiveTwinStillWinsTheGoalItsRetiredTwinAlsoExported(@TempDir Path tmp) throws Exception {
		Path library = TestSpecs.library(tmp, "dup-a", "dup-b");
		stamp(library.resolve("dup-b"), "RETIRED");
		IngestedSource ingested = core().ingest(TestSpecs.resolve(library));

		// The retired twin's exclusion is reported, but it must not block the goal the
		// live spec still exports: the run is attempted rather than refused as
		// retired.
		assertThat(ingested.specForGoal("sameGoal").name()).isEqualTo("dup-a");
		assertThat(ingested.excluded()).extracting(IngestedSource.ExcludedSpec::name).containsExactly("dup-b");
		assertThatCode(() -> core().run(ingested, "sameGoal", "input", null, TrustTier.STANDARD))
			.doesNotThrowAnyException();
	}

	@Test
	void aDegradedSpecIsStillDeployed(@TempDir Path tmp) throws Exception {
		Path library = TestSpecs.library(tmp, "extract", "explain");
		stamp(library.resolve("explain"), "DEGRADED");

		IngestedSource ingested = core().ingest(TestSpecs.resolve(library));

		assertThat(ingested.goalNames()).containsExactlyInAnyOrder("briefDone", "explainDone");
		assertThat(ingested.excluded()).isEmpty();
	}

	@Test
	void aMissingGoalFailsListingTheAvailableGoals(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(TestSpecs.resolve(TestSpecs.library(tmp, "extract", "explain")));

		assertThatThrownBy(() -> core().run(ingested, "nope", "input", null, TrustTier.STANDARD))
			.isInstanceOf(GoalNotFoundException.class)
			.hasMessageContaining("No goal named 'nope'")
			.hasMessageContaining("briefDone")
			.hasMessageContaining("explainDone");
	}

	@Test
	void unmetPreconditionsFailNamingTheUnmetPrecondition(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(TestSpecs.resolve(TestSpecs.library(tmp, "unreachable")));

		RunOutcome outcome = core().run(ingested, "ghostDone", "any input", null, TrustTier.STANDARD);

		assertThat(outcome.success()).isFalse();
		assertThat(outcome.output()).isNull();
		assertThat(outcome.error()).contains("Goal 'ghostDone' not achieved")
			.contains("unmet precondition")
			.contains("GhostThing");
	}

	@Test
	void aHighTrustStepIsBlockedUnderTheStandardTier(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(TestSpecs.resolve(TestSpecs.library(tmp, "shell")));

		assertThatThrownBy(() -> core().run(ingested, "cliDone", "ls", null, TrustTier.STANDARD))
			.isInstanceOf(TrustTierBlockedException.class)
			.hasMessageContaining("agent specification 'shell'")
			.hasMessageContaining("shell")
			.hasMessageContaining("standard");
	}

	@Test
	void theGrantedHighTierPassesTheGate(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(TestSpecs.resolve(TestSpecs.library(tmp, "shell")));

		// Under HIGH the tier gate passes; the run then fails at the offline model call,
		// never at the tier.
		RunOutcome outcome = core().run(ingested, "cliDone", "ls", null, TrustTier.HIGH);

		assertThat(outcome.success()).isFalse();
		assertThat(outcome.error()).doesNotContain("blocked by trust tier");
	}

	@Test
	void aDomainTypedEntryRunsFromASuppliedValue(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(domainEntrySpec(tmp));

		// The goal declares a domain-typed starting input; the run supplies the declared
		// type from the run's string. The run reaches the offline model call — it neither
		// fails to supply the entry nor leaves the plan's input unmet.
		RunOutcome outcome = core().run(ingested, "performResearch", "{\"topic\":\"the moon\"}", null,
				TrustTier.STANDARD);

		assertThat(outcome.success()).isFalse();
		assertThat(outcome.error()).doesNotContain("unmet precondition");
		assertThat(outcome.error()).doesNotContain("could not be read as the declared starting type");
	}

	@Test
	void aStepDeclaringACarriedSkillIsReportedAttachedAtIngest(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(skillDir(tmp, "notes", "notes", null));

		// The report is the whole offline claim: a deployed AgentScope publishes no tool
		// list, so the alternative to saying what was attached is saying nothing at all.
		assertThat(ingested.report().lines()).anyMatch((line) -> line.contains("read -> [ask-skills]"));
		// The unresolved wording, whatever it says, is what the control below looks for:
		// a declaration that failed to resolve has to leave a line saying so.
		assertThat(ingested.report().lines()).noneMatch((line) -> line.contains("declares reference"));
	}

	@Test
	void aStepDeclaringASharedSkillIsReportedAttachedUnderSharedSkills(@TempDir Path tmp) throws Exception {
		// The skill sits in the source root's skills/, not in the spec, which is the
		// shared route rather than the spec's own — and the container it attaches to is
		// named for that route, which is also the prefix the callable names carry.
		IngestedSource ingested = core().ingest(skillDir(tmp, null, "shared-notes", "shared-notes"));

		assertThat(ingested.report().lines()).anyMatch((line) -> line.contains("read -> [shared-skills]"));
	}

	@Test
	void aStepDeclaringASkillNoFolderCarriesIsRefusedBeforeItRuns(@TempDir Path tmp) throws Exception {
		ResolvedSpecSource source = skillDir(tmp, "notes", "no-such-skill", null);

		// The validator is the front door and it names the mistake, so a dangling
		// declaration does not reach a run at all. The wrapper's own dangling report is
		// therefore the backstop for a path that bypasses validation, which
		// ReferenceAwareStepSpecRepositoryTest pins directly.
		assertThat(source.specs()).isEmpty();
		assertThat(source.warnings()).anyMatch((warning) -> warning.contains("declares reference 'no-such-skill'"));
		// And the line that ends the run carries it too: an ingest that resolves to
		// nothing never reaches the report that would otherwise name the declaration, so
		// the reader of a four-second exit would otherwise see only an empty source.
		assertThatThrownBy(() -> core().ingest(source)).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("contains no agent specs")
			.hasMessageContaining("no-such-skill");
	}

	@Test
	void referencesDeclaredOrRemovedLeaveThePlannersStepSequenceUntouched(@TempDir Path declaredDir,
			@TempDir Path bareDir) throws Exception {
		IngestedSource declared = core().ingest(skillDir(declaredDir, "notes", "notes", null));
		IngestedSource bare = core().ingest(skillDir(bareDir, "notes", null, null));

		assertThat(declared.report().lines()).anyMatch((line) -> line.contains("read -> [ask-skills]"));
		assertThat(bare.report().lines()).noneMatch((line) -> line.contains("read ->"));

		assertThat(graph(declared)).as("the graph the planner reasons over").isEqualTo(graph(bare));
		assertThat(names(declared)).as("the same steps, in the same order").isEqualTo(names(bare));
	}

	@Test
	void aStepDeclaringNoReferenceIsReportedAsAttachedToNothing(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(skillDir(tmp, "notes", null, null));

		// The spec carries the skill on disk and the container has tools to offer, so the
		// silence here is the spec's own declaration rather than an absent folder.
		assertThat(ingested.report().lines()).noneMatch((line) -> line.contains("read ->"));
		assertThat(ingested.report().lines()).noneMatch((line) -> line.contains("declares reference"));
	}

	@Test
	void aStepGivenASkillAndADocumentIsAttachedToBoth(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(twoKindSpec(tmp, "notes", "domain-guide"));

		assertThat(ingested.goalNames()).as("the spec deployed").contains("answered");
		// Two kinds, one step, one line: the container the skill folder holds and the
		// document the step's own declaration carries. Every case above declares a
		// single name, and a single-name step resolves whichever kind the run happens to
		// read — a run that kept only skills would pass all of them. This is the case
		// where the two doors have to be open at once.
		assertThat(ingested.report().lines()).anyMatch((line) -> line.contains("read -> [ask-skills, domain-guide]"));
		assertThat(ingested.report().lines()).as("nothing declared failed to resolve")
			.noneMatch((line) -> line.contains("declares reference"));
	}

	@Test
	void eachKindResolvesOnItsOwnThroughTheSameSeam(@TempDir Path skillDir, @TempDir Path documentDir)
			throws Exception {
		IngestedSource skill = core().ingest(twoKindSpec(skillDir, "notes"));
		IngestedSource document = core().ingest(twoKindSpec(documentDir, "domain-guide"));

		// The pair that keeps the test above from passing by accident: the spec is the
		// same spec either way, so each name really is carried and each resolves alone.
		assertThat(skill.report().lines()).anyMatch((line) -> line.contains("read -> [ask-skills]"));
		assertThat(document.report().lines()).anyMatch((line) -> line.contains("read -> [domain-guide]"));
	}

	@Test
	void aReferenceTheSpecAskedToBeUnfoldedIsReportedInThatForm(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(formsSpec(tmp, true));

		// What the step was given, in which shape, on the record rather than in the
		// platform's internals: the spec asked for one of its two references to sit
		// behind the unfolding facade, and the run says which of the two it did. The name
		// is the one the step declared, so this line reads against the spec's own file
		// and not against the container names the line above it uses.
		assertThat(ingested.report().lines())
			.anyMatch((line) -> line.contains("read forms [notes direct, notes-dir unfolding]"));
	}

	@Test
	void aSpecThatAskedForNothingReportsEveryReferenceItGaveAsDirect(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(formsSpec(tmp, false));

		// The control, and the reason the test above is not a tautology: the same spec
		// with the switch omitted reports both names direct. A report line that printed
		// "unfolding" whenever it saw a facade, or one that never said anything at all,
		// reddens one of these two and not neither.
		assertThat(ingested.report().lines())
			.anyMatch((line) -> line.contains("read forms [notes direct, notes-dir direct]"));
	}

	@Test
	void aRoleSpelledWronglyIsNamedByTheRunAsWellAsByTheResolver(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(roleSpec(tmp, MISSPELLED_ROLE));

		// The declaration is a pass-through. Nothing reads a tool-group name before the
		// prompt asks the resolver for it, so the spec deploys carrying the misspelling
		// verbatim rather than being refused for it.
		assertThat(ingested.goalNames()).as("the spec deploys").contains("roleDone");
		assertThat(roles(ingested)).as("with the misspelling intact on the deployed action").contains(MISSPELLED_ROLE);

		// The platform's own answer is unchanged by anything here: a null group whose
		// failure message names the role. It is what a step discovers when it runs, and
		// the reason a misspelling is findable at all.
		ToolGroupResolution resolution = resolve(MISSPELLED_ROLE);
		assertThat(resolution.getResolvedToolGroup()).as("nothing answers the misspelling").isNull();
		assertThat(resolution.getFailureMessage()).as("and the answer says so, by name").contains(MISSPELLED_ROLE);

		// The delta's first case: the RUN names it too, rather than leaving the naming to
		// an answer nobody prints. The skill folder guarantees the report is not empty
		// for other reasons, so a line naming the role is the seam speaking, not noise.
		assertThat(ingested.report().lines()).as("the report is not empty").isNotEmpty();
		assertThat(ingested.report().lines()).as("and one line of it names the role that resolved to nothing")
			.anyMatch((line) -> line.contains(MISSPELLED_ROLE) && line.contains("registered nothing from"));
	}

	@Test
	void aResolvedRoleIsReportedAsNoFailureAndTheMisspellingIsTheOneNamed(@TempDir Path resolvesDir,
			@TempDir Path missesDir) throws Exception {
		IngestedSource resolved = core().ingest(roleSpec(resolvesDir, "file"));
		IngestedSource spelledWrong = core().ingest(roleSpec(missesDir, MISSPELLED_ROLE));

		// The resolver is alive here and the two declarations genuinely differ at it, so
		// what the reports say about them is about the reports rather than a dead
		// resolver.
		assertThat(resolve("math").getResolvedToolGroup()).as("upstream's own role resolves here").isNotNull();
		assertThat(resolve("file").getResolvedToolGroup()).as("and so does the addon's").isNotNull();
		assertThat(resolve(MISSPELLED_ROLE).getResolvedToolGroup()).isNull();

		// The delta's second case: a role that resolved and was offered is not named as a
		// failure anywhere, so an empty tool loop from a model that simply did not use
		// the tool cannot read as a resolution failure.
		assertThat(resolved.report().lines()).as("a resolved role is not named as a failure anywhere")
			.noneMatch((line) -> line.contains("file") && line.contains("registered nothing"));

		// And the two reports no longer read alike, which is the whole point of the run
		// line: the misspelling is named and the resolved declaration is silent.
		assertThat(spelledWrong.report().lines()).anyMatch((line) -> line.contains(MISSPELLED_ROLE));
		assertThat(resolved.report().lines()).noneMatch((line) -> line.contains(MISSPELLED_ROLE));
	}

	@Test
	void anUnresolvedRoleAndATierDenialAreTwoDifferentSentences(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(roleSpec(tmp, MISSPELLED_ROLE, "shell"));

		// One spec, two failures of the same kind of declaration: a role nothing answers,
		// and a role that answers but the granted tier will not run. They arrive on
		// different lines and in different words, because the fixes differ — one is a
		// typo or a group nobody registers, the other is a tier the operator chose.
		assertThat(ingested.report().lines()).anyMatch((line) -> line.contains(MISSPELLED_ROLE));
		assertThat(ingested.report().lines()).as("the ingest line says nothing about tiers")
			.noneMatch((line) -> line.contains("trust tier"));

		assertThatThrownBy(() -> core().run(ingested, ingested.goalNames().get(0), "answer", null, TrustTier.STANDARD))
			.isInstanceOf(TrustTierBlockedException.class)
			.hasMessageContaining("Run blocked by trust tier")
			.hasMessageContaining("shell");
	}

	@Test
	void aPinnedModelIsNamedOverAStepThatDeclaresOne(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(modelDeclaringSpec(tmp), "pinned-model");

		// The run-pin wins (the operator's knob), and the report says so per step: which
		// of the declared and the pinned model the step runs with is never left to be
		// discovered at run time.
		assertThat(ingested.report().lines()).anyMatch((line) -> line.contains("withModel")
				&& line.contains("declared-model") && line.contains("pinned-model"));
	}

	@Test
	void aStepThatDeclaresAModelIsSilentWhenTheRunPinsNone(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = core().ingest(modelDeclaringSpec(tmp));

		// With no pin there is no overwrite: the step's declared model stands, and the
		// report has nothing to say about it.
		assertThat(ingested.report().lines())
			.noneMatch((line) -> line.contains("withModel") && line.contains("declared-model"));
	}

	private ResolvedSpecSource modelDeclaringSpec(Path tmp) throws IOException {
		Path spec = Files.createDirectories(tmp.resolve("models"));
		Files.writeString(spec.resolve("manifest.yml"), "name: models\nversion: 0.1.0\n");
		Files.createDirectories(spec.resolve("types"));
		Files.writeString(spec.resolve("goal.yml"), """
				stepType: goal
				name: modelDone
				description: "Reached from a step that declares a model"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""");
		Files.createDirectories(spec.resolve("steps"));
		Files.writeString(spec.resolve("steps/withModel.yml"), """
				stepType: action
				name: withModel
				description: "Declares its model options"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				llm:
				  model: declared-model
				  temperature: 0.2
				prompt: |
				  Use what you were given. {{userInput.content}}
				""");
		return SpecSource.parse("folder:" + spec.toAbsolutePath().getParent()).resolve();
	}

	@SpringBootTest(properties = { "OPENAI_CUSTOM_API_KEY=test", "OPENAI_CUSTOM_MODELS=test-model",
			"embabel.models.default-llm=test-model", "embabel.agent.platform.tools.includes.file.tools=anything",
			"embabel.agent.platform.action-qos.default.max-attempts=1" })
	@Nested
	@DisplayName("with upstream's includes map also claiming file")
	class UpstreamAlsoClaimsFile {

		@Autowired
		private AgentPlatform shadowed;

		@Test
		void theShadowedRoleIsNotReportedAsUnresolved(@TempDir Path tmp) throws Exception {
			assertThat(this.shadowed.getToolGroupResolver()
				.resolveToolGroup(new ToolGroupRequirement("file", Set.of(), null))
				.getResolvedToolGroup()).as("the role resolves, through the shadowing group").isNotNull();

			IngestedSource ingested = new RuntimeCore(this.shadowed).ingest(roleSpec(tmp, "file"));

			assertThat(ingested.report().lines()).as("so the run does not call it a role that registered nothing")
				.noneMatch((line) -> line.contains("registered nothing"));
		}

	}

	/**
	 * The boot with the {@code file} group switched off by the operator, which is the
	 * third way a declaration fails and is not the same finding as a name nothing
	 * answers.
	 */
	@SpringBootTest(properties = { "OPENAI_CUSTOM_API_KEY=test", "OPENAI_CUSTOM_MODELS=test-model",
			"embabel.models.default-llm=test-model", "embabel-smith.tools.file.enabled=false",
			"embabel.agent.platform.action-qos.default.max-attempts=1" })
	@Nested
	@DisplayName("with the file group switched off")
	class FileGroupSwitchedOff {

		@Autowired
		private AgentPlatform switched;

		@Autowired
		private CodingToolsBootReport boot;

		@Test
		void theRunNamesTheGapAndTheAddonNamesTheDecision(@TempDir Path tmp) throws Exception {
			IngestedSource ingested = new RuntimeCore(this.switched).ingest(roleSpec(tmp, "file"));

			// What the runtime is entitled to say, and no more: the name is there and
			// nothing answers it. It does not claim a typo it cannot see.
			assertThat(ingested.report().lines())
				.anyMatch((line) -> line.contains("file") && line.contains("registered nothing from"));

			// Which is why the switch's own account has to be on the same run: the addon
			// owns the property, so the sentence that says an operator decided this is
			// its boot line rather than the ingest's.
			assertThat(this.boot.registeredNothing()).contains("file: disabled by configuration");
		}

	}

	private ResolvedSpecSource roleSpec(Path tmp, String... roles) throws IOException {
		Path spec = Files.createDirectories(tmp.resolve("roles"));
		Files.writeString(spec.resolve("manifest.yml"), "name: roles\nversion: 0.1.0\n");
		Files.createDirectories(spec.resolve("types"));
		Files.writeString(spec.resolve("goal.yml"), """
				stepType: goal
				name: roleDone
				description: "Reached from a step that declares one tool group"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""");
		Files.createDirectories(spec.resolve("steps"));
		Files.writeString(spec.resolve("steps/declared.yml"), """
				stepType: action
				name: declared
				description: "Declares one tool group and answers"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				toolGroups:
				  - %s
				prompt: |
				  Use what you were given. {{userInput.content}}
				""".formatted(String.join("\n  - ", roles)));
		Files.writeString(spec.resolve("steps/undeclared.yml"), """
				stepType: action
				name: undeclared
				description: "Declares no tool group"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				prompt: |
				  Summarise the answer. {{userInput.content}}
				""");
		writeSkill(Files.createDirectories(spec.resolve("skills/notes")), "notes",
				"carried so the ingest has a line to print");
		return SpecSource.parse("folder:" + spec.toAbsolutePath().getParent()).resolve();
	}

	/**
	 * The roles the deployed actions ask for, across every step.
	 * @param ingested the ingest to read
	 * @return the declared role names
	 */
	private static List<String> roles(IngestedSource ingested) {
		return ingested.agent()
			.getActions()
			.stream()
			.flatMap((action) -> action.getToolGroups().stream())
			.map(ToolGroupRequirement::getRole)
			.toList();
	}

	private ToolGroupResolution resolve(String role) {
		return this.platform.getToolGroupResolver().resolveToolGroup(new ToolGroupRequirement(role, Set.of(), null));
	}

	/**
	 * A tool-group role that resolves to nothing by construction: the addon's {@code
	 * shell} role with one letter doubled, so it cannot match a registered group and
	 * cannot be mistaken for a name this repo chose on purpose.
	 */
	private static final String MISSPELLED_ROLE = "shelll";

	private ResolvedSpecSource skillDir(Path tmp, String ownSkill, String declared, String sharedSkill)
			throws IOException {
		Path spec = Files.createDirectories(tmp.resolve("ask"));
		Files.writeString(spec.resolve("manifest.yml"), "name: ask\nversion: 0.1.0\n");
		// A spec is only well-formed with its types directory present, even empty —
		// validation refuses one without it.
		Files.createDirectories(spec.resolve("types"));
		Files.writeString(spec.resolve("goal.yml"), """
				stepType: goal
				name: answered
				description: "Answered from the working directory"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""");
		Files.createDirectories(spec.resolve("steps"));
		Files.writeString(spec.resolve("steps/read.yml"), """
				stepType: action
				name: read
				description: "Read one file and answer"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				toolGroups:
				  - file
				%sprompt: |
				  Name one file. {{userInput.content}}
				""".formatted(declared == null ? "" : "references:\n  - " + declared + "\n"));
		// A second step, so the two ingests are compared on a sequence rather than on one
		// name. It declares nothing in either variant — the reference declaration is the
		// only difference between the two specs this feeds.
		Files.writeString(spec.resolve("steps/answer.yml"), """
				stepType: action
				name: answer
				description: "Answer from the request"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				prompt: |
				  Summarise the reading. {{userInput.content}}
				""");
		if (ownSkill != null) {
			writeSkill(Files.createDirectories(spec.resolve("skills/" + ownSkill)), ownSkill, "carried by the spec");
		}
		if (sharedSkill != null) {
			writeSkill(Files.createDirectories(tmp.resolve("skills/" + sharedSkill)), sharedSkill,
					"carried by the source root");
		}
		return SpecSource.parse("folder:" + tmp.toAbsolutePath()).resolve();
	}

	private ResolvedSpecSource twoKindSpec(Path tmp, String... declared) throws IOException {
		Path spec = Files.createDirectories(tmp.resolve("ask"));
		Files.writeString(spec.resolve("manifest.yml"), "name: ask\nversion: 0.1.0\n");
		Files.createDirectories(spec.resolve("types"));
		Files.writeString(spec.resolve("goal.yml"), """
				stepType: goal
				name: answered
				description: "Answered with the spec's own document"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""");
		Files.createDirectories(spec.resolve("steps"));
		StringBuilder references = new StringBuilder();
		for (String name : declared) {
			// The document name is the spec's own declaration, carried inline in the
			// step; the other names are the spec's skills, asked for as bare entries.
			if ("domain-guide".equals(name)) {
				references.append("  - name: domain-guide\n")
					.append("    kind: document\n")
					.append("    path: docs/domain.md\n");
			}
			else {
				references.append("  - ").append(name).append('\n');
			}
		}
		Files.writeString(spec.resolve("steps/read.yml"), """
				stepType: action
				name: read
				description: "Read the document and answer"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				references:
				%sprompt: |
				  Name one file. {{userInput.content}}
				""".formatted(references));
		Files.writeString(spec.resolve("steps/answer.yml"), """
				stepType: action
				name: answer
				description: "Answer from the request"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				prompt: |
				  Summarise the reading. {{userInput.content}}
				""");
		writeSkill(Files.createDirectories(spec.resolve("skills/notes")), "notes", "carried by the spec");
		Files.createDirectories(spec.resolve("docs"));
		Files.writeString(spec.resolve("docs/domain.md"), "The domain of the ask spec, carried by the spec.\n");
		return SpecSource.parse("folder:" + tmp.toAbsolutePath()).resolve();
	}

	private ResolvedSpecSource formsSpec(Path tmp, boolean asks) throws IOException {
		Path spec = Files.createDirectories(tmp.resolve("ask"));
		Files.writeString(spec.resolve("manifest.yml"), "name: ask\nversion: 0.1.0\n");
		Files.createDirectories(spec.resolve("types"));
		Files.writeString(spec.resolve("goal.yml"), """
				stepType: goal
				name: answered
				description: "Answered from the spec's folder"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""");
		Files.createDirectories(spec.resolve("steps"));
		Files.writeString(spec.resolve("steps/read.yml"), """
				stepType: action
				name: read
				description: "Read the folder and answer"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				references:
				  - notes
				  - name: notes-dir
				    kind: directory
				    path: docs
				%sprompt: |
				  Name one file. {{userInput.content}}
				""".formatted(asks ? "    unfolding: true\n" : ""));
		writeSkill(Files.createDirectories(spec.resolve("skills/notes")), "notes", "carried by the spec");
		Files.createDirectories(spec.resolve("docs"));
		Files.writeString(spec.resolve("docs/one.md"), "One file in the folder.\n");
		return SpecSource.parse("folder:" + tmp.toAbsolutePath()).resolve();
	}

	/** A spec whose goal declares its export scope, name and a starting input type. */
	private ResolvedSpecSource declaredExportSpec(Path tmp) throws IOException {
		Path spec = Files.createDirectories(tmp.resolve("research"));
		Files.writeString(spec.resolve("manifest.yml"), "name: research\nversion: 0.1.0\n");
		// A spec is only well-formed with its types directory present, even empty —
		// validation refuses one without it.
		Files.createDirectories(spec.resolve("types"));
		Files.writeString(spec.resolve("goal.yml"), """
				stepType: goal
				name: performResearch
				description: "The research is done"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				remote: true
				exportName: researchTool
				startingInputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				""");
		Files.createDirectories(spec.resolve("steps"));
		Files.writeString(spec.resolve("steps/research.yml"), """
				stepType: action
				name: research
				description: "Do the research"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				prompt: |
				  Research: {{userInput.content}}
				""");
		return SpecSource.parse("folder:" + tmp.toAbsolutePath()).resolve();
	}

	// A goal whose entry is a domain-typed starting input: the step takes the declared
	// type and produces the goal's output, so the run must supply a value of that type
	// rather than raw user text. The type is declared in types/ so the validator resolves
	// it; the run resolves the same name to the JVM class behind it.
	private ResolvedSpecSource domainEntrySpec(Path tmp) throws IOException {
		Path spec = Files.createDirectories(tmp.resolve("research"));
		Files.writeString(spec.resolve("manifest.yml"), "name: research\nversion: 0.1.0\n");
		Files.createDirectories(spec.resolve("types"));
		Files.writeString(spec.resolve("types/ResearchSubject.yml"), """
				name: ResearchSubject
				description: "the subject of the research"
				ownProperties:
				  - name: topic
				    type: string
				    description: "what to research"
				parents: []
				creationPermitted: true
				""");
		Files.writeString(spec.resolve("goal.yml"), """
				stepType: goal
				name: performResearch
				description: "The research is done"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				startingInputTypeNames:
				  - org.iromu.embabel.smith.runtime.core.ResearchSubject
				""");
		Files.createDirectories(spec.resolve("steps"));
		Files.writeString(spec.resolve("steps/research.yml"), """
				stepType: action
				name: research
				description: "Do the research"
				inputTypeNames:
				  - org.iromu.embabel.smith.runtime.core.ResearchSubject
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				prompt: |
				  Research: {{researchSubject.topic}}
				""");
		return SpecSource.parse("folder:" + tmp.toAbsolutePath()).resolve();
	}

	private static List<String> graph(IngestedSource ingested) {
		return ingested.agent().getActions().stream().map(RuntimeCoreIT::describe).toList();
	}

	/**
	 * The step names, in order — the sequence itself, without the columns.
	 * @param ingested the ingest to read
	 * @return the deployed action names
	 */
	private static List<String> names(IngestedSource ingested) {
		return ingested.agent().getActions().stream().map(Action::getName).toList();
	}

	private static String describe(Action action) {
		return action.getName() + " takes=" + bindings(action.getInputs()) + " leaves=" + bindings(action.getOutputs())
				+ " needs=" + conditions(action.getPreconditions()) + " gives=" + conditions(action.getEffects())
				+ " roles=" + action.getToolGroups().stream().map(ToolGroupRequirement::getRole).sorted().toList();
	}

	private static List<String> bindings(Set<IoBinding> bindings) {
		return bindings.stream().map(String::valueOf).sorted().toList();
	}

	private static List<String> conditions(Map<String, ConditionDetermination> conditions) {
		return conditions.entrySet().stream().map((entry) -> entry.getKey() + "=" + entry.getValue()).sorted().toList();
	}

	private static void writeSkill(Path folder, String name, String says) throws IOException {
		Files.writeString(folder.resolve("SKILL.md"),
				"---\nname: " + name + "\ndescription: \"A skill " + says + "\"\n---\n\nList the directory.\n");
	}

}
