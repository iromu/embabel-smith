/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

import com.embabel.agent.api.common.PlannerType;
import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.AgentProcessPlanFormulatedEvent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.ProcessOptions;
import com.embabel.agent.core.ToolGroupRequirement;
import com.embabel.agent.core.ToolGroupMetadata;
import com.embabel.smith.specsource.SpecSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * What a run may reach does not depend on which planner it was given: the shipped pack is
 * run under every {@link PlannerType} and the five facts that decide reach are compared
 * leg to leg. Nothing here runs a model — each leg fails at its first model call, so any
 * difference between legs can only come from the planner.
 *
 * <p>
 * The legs are compared rather than asserted per leg. Three subtraction controls keep it
 * non-vacuous: the strategy is shown to reach the platform's run call, the same ingest
 * measured under the other tier differs, and the same legs are read a second way from the
 * plan the platform says it formed (which does move with the choice while the reach does
 * not).
 *
 * See docs/architecture/runtime.md §Planner selection and §Evidence.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
		"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
		// Fail fast on action failures (ActionQos defaults to 5 attempts with backoff).
		"embabel.agent.platform.action-qos.default.max-attempts=1",
		// A dead endpoint fails every invocation, so the 10-attempt data-binding ladder
		// is pure waiting.
		"embabel.agent.platform.llm-operations.data-binding.max-attempts=1" })
@Import(PlannerReachInvarianceIT.PlanRecordingsConfiguration.class)
class PlannerReachInvarianceIT {

	/** The goal the generic pack exports at the end of its progression. */
	private static final String GOAL = "taskReported";

	/** From the platform's enum, so a new strategy joins the comparison by existing. */
	private static final List<String> STRATEGIES = Arrays.stream(PlannerType.values()).map(Enum::name).toList();

	/** The definition that exports the goal, retired in the lifecycle leg. */
	private static final String GOAL_PACK = "verify";

	/**
	 * The name {@code verify}'s own manifest declares, which is what a block names — not
	 * the folder, and not something the runtime prepends.
	 */
	private static final String GOAL_PACK_NAME = "skill-first-verify";

	@TempDir
	Path tmp;

	@Autowired
	private AgentPlatform platform;

	@Autowired
	private PlanRecordings plans;

	@Test
	void theFourStrategiesOfferTheSameReach() throws IOException {
		Map<String, Reach> byStrategy = new LinkedHashMap<>();
		Map<String, String> ranUnder = new LinkedHashMap<>();

		for (String strategy : STRATEGIES) {
			// Remembers the options handed to the run call: a leg that never passed a
			// strategy over still prints an identical reach.
			RecordingPlatform recorder = new RecordingPlatform(this.platform);
			RuntimeCore core = new RuntimeCore(recorder.proxy());
			IngestedSource ingested = core.ingest(SpecSource.parse("folder:" + shipped(this.tmp, strategy)).resolve());
			RunOutcome outcome = core.run(ingested, GOAL, "carry the task through", strategy, TrustTier.HIGH);

			assertThat(outcome.plannerName())
				.as("%s has to be the strategy that ran, or the comparison below compares one run four" + " times",
						strategy)
				.isEqualTo(strategy);
			assertThat(outcome.plannerChoice().origin()).as("and the run's word is what chose it, not a default")
				.isEqualTo(PlannerResolver.Origin.RUN_CHOICE);
			assertThat(recorder.options).as("%s reached the call that starts a run", strategy).isNotNull();
			assertThat(recorder.options.getPlannerType())
				.as("%s is what the platform was actually told, not merely what was chosen upstream of it", strategy)
				.isEqualTo(PlannerType.valueOf(strategy));

			byStrategy.put(strategy, reach(ingested, TrustTier.HIGH));
			ranUnder.put(strategy, outcome.plannerName());
		}

		assertThat(ranUnder.values()).as("four distinct strategies, from the platform's own enum")
			.containsExactlyElementsOf(STRATEGIES);

		Reach first = byStrategy.get(STRATEGIES.get(0));
		for (Map.Entry<String, Reach> leg : byStrategy.entrySet()) {
			assertThat(leg.getValue()).as("%s offers what %s offers", leg.getKey(), STRATEGIES.get(0)).isEqualTo(first);
		}

		// Printed because the docs quote the reach as a measured table.
		System.out.println("[reach] " + STRATEGIES + " all give " + first);

		assertThat(first.roles()).as("the pack declares roles, or there is no reach to hold constant")
			.contains("file", "shell");
		assertThat(first.resolution().values())
			.as("and the platform answers each of them the same way it would under any planner")
			.allMatch((answer) -> answer.equals("resolves") || answer.startsWith("unresolved: "));
	}

	@Test
	void aRetiredPackIsHeldOutUnderEveryStrategy() throws IOException {
		Map<String, String> blocked = new LinkedHashMap<>();

		for (String strategy : STRATEGIES) {
			Path source = shipped(this.tmp, strategy + "-retired");
			Files.writeString(source.resolve(GOAL_PACK).resolve("lifecycle.yml"), "state: \"RETIRED\"\n");

			RuntimeCore core = new RuntimeCore(this.platform);
			IngestedSource ingested = core.ingest(SpecSource.parse("folder:" + source).resolve());

			assertThatExceptionOfType(LifecycleBlockedException.class)
				.as("%s cannot reach a goal its only exporter lost to retirement", strategy)
				.isThrownBy(() -> core.run(ingested, GOAL, "carry the task through", strategy, TrustTier.HIGH))
				.satisfies((block) -> {
					// Equality, not a substring: the folder name is a suffix of the
					// deployed name, so a substring match passes for any pack.
					assertThat(block.packName()).isEqualTo(GOAL_PACK_NAME);
					blocked.put(strategy, block.getMessage());
				});
		}

		assertThat(blocked).as("every strategy is refused the same way, by the same sentence")
			.hasSize(STRATEGIES.size());
		String first = blocked.get(STRATEGIES.get(0));
		for (Map.Entry<String, String> leg : blocked.entrySet()) {
			assertThat(leg.getValue()).as("%s is blocked in the same words as %s", leg.getKey(), STRATEGIES.get(0))
				.isEqualTo(first);
		}
		assertThat(first).contains(GOAL_PACK_NAME, GOAL, LifecycleBlockedException.PREFIX);
	}

	@Test
	void theSameMeasurementUnderTheOtherTierDiffersSoTheComparisonIsNotATautology() throws IOException {
		Path source = shipped(this.tmp, "tiers");
		IngestedSource ingested = new RuntimeCore(this.platform).ingest(SpecSource.parse("folder:" + source).resolve());

		Reach high = reach(ingested, TrustTier.HIGH);
		Reach standard = reach(ingested, TrustTier.STANDARD);

		assertThat(high.verdicts()).as("the two readings disagree, so the instrument is reading something")
			.isNotEqualTo(standard.verdicts());
		assertThat(high.verdicts().get("shell")).as("under the high tier the write-capable role is allowed")
			.isEqualTo("allowed");
		assertThat(standard.verdicts().get("shell"))
			.as("under the standard tier it is the same role refused, not a different role missing")
			.isEqualTo("refused");
		assertThat(standard.verdicts().get("file")).as("and the role both tiers cover is covered in both")
			.isEqualTo("allowed");

		assertThat(standard.roles()).isEqualTo(high.roles());
		assertThat(standard.resolution()).isEqualTo(high.resolution());
		assertThat(standard.registered()).isEqualTo(high.registered());
		assertThat(standard.exclusions()).isEqualTo(high.exclusions());

		// The refusal is not a note on the way past: the tier stops the run before any
		// planner is chosen, so it cannot be a planner's decision about what to reach.
		assertThatExceptionOfType(TrustTierBlockedException.class)
			.isThrownBy(() -> new RuntimeCore(this.platform).run(ingested, GOAL, "carry the task through",
					STRATEGIES.get(0), TrustTier.STANDARD))
			.satisfies((block) -> assertThat(block.violations())
				.anyMatch((violation) -> violation.disallowedGroups().contains("shell")));
	}

	/**
	 * What one run can reach, as the five facts that decide it.
	 *
	 * @param roles the tool-group roles the deployed actions ask for
	 * @param resolution what the platform's resolver answers for each role
	 * @param verdicts whether the tier allows each role
	 * @param registered the roles registered on the booted platform
	 * @param exclusions what the ingest took out and said it took out
	 * @author Ivan Rodriguez
	 */
	private record Reach(List<String> roles, Map<String, String> resolution, Map<String, String> verdicts,
			List<String> registered, List<String> exclusions) {
	}

	/**
	 * Measure the reach of an ingest under one tier.
	 * @param ingested the packs as ingested
	 * @param tier the tier to ask the verdicts under
	 * @return the reach, in a form that can be compared leg to leg
	 */
	private Reach reach(IngestedSource ingested, TrustTier tier) {
		List<String> roles = ingested.agent()
			.getActions()
			.stream()
			.flatMap((action) -> action.getToolGroups().stream())
			.map(ToolGroupRequirement::getRole)
			.distinct()
			.sorted()
			.toList();

		Map<String, String> resolution = new TreeMap<>();
		Map<String, String> verdicts = new TreeMap<>();
		for (String role : roles) {
			var group = this.platform.getToolGroupResolver()
				.resolveToolGroup(new ToolGroupRequirement(role, Set.of(), null));
			resolution.put(role,
					(group.getResolvedToolGroup() != null) ? "resolves" : "unresolved: " + group.getFailureMessage());
			verdicts.put(role, tier.allows(role) ? "allowed" : "refused");
		}

		List<String> registered = this.platform.getToolGroupResolver()
			.availableToolGroups()
			.stream()
			.map(ToolGroupMetadata::getRole)
			.sorted()
			.toList();

		List<String> exclusions = ingested.report()
			.lines()
			.stream()
			.filter((line) -> line.contains("excluded as retired") || line.contains("refused by the source"))
			.toList();

		return new Reach(roles, resolution, verdicts, registered, exclusions);
	}

	/**
	 * Copy the shipped generic pack into the run's own directory, so a leg that edits the
	 * copy cannot reach the pack the next leg reads.
	 * @param into the directory to copy into
	 * @param name the leg's own subdirectory, kept distinct across legs
	 * @return the directory holding the copied pack
	 * @throws IOException if the pack cannot be copied
	 */
	private static Path shipped(Path into, String name) throws IOException {
		Path destination = into.resolve(name);
		Path pack = agentSpecs().resolve("skill-first-agent");
		try (Stream<Path> walk = Files.walk(pack)) {
			for (Path path : walk.toList()) {
				Path target = destination.resolve(pack.relativize(path).toString());
				if (Files.isDirectory(path)) {
					Files.createDirectories(target);
				}
				else {
					Files.createDirectories(target.getParent());
					Files.copy(path, target);
				}
			}
		}
		return destination;
	}

	/**
	 * Locates the repository's {@code agent-specs/} by walking up from the working
	 * directory, which is the module directory under Maven — the same route the other
	 * offline pack tests take to the checked-in packs.
	 * @return the directory holding the shipped definitions
	 */
	private static Path agentSpecs() {
		Path dir = Path.of("").toAbsolutePath();
		while (dir != null) {
			Path candidate = dir.resolve("agent-specs");
			if (Files.isDirectory(candidate)) {
				return candidate;
			}
			dir = dir.getParent();
		}
		throw new IllegalStateException("Could not locate the repository's agent-specs directory");
	}

	/**
	 * Forwards everything to the real platform, remembering the options of the run it was
	 * asked for, so a leg can be shown to have handed a strategy over rather than merely
	 * picked one.
	 */
	private static final class RecordingPlatform {

		private final AgentPlatform delegate;

		private ProcessOptions options;

		private RecordingPlatform(AgentPlatform delegate) {
			this.delegate = delegate;
		}

		private AgentPlatform proxy() {
			return (AgentPlatform) Proxy.newProxyInstance(AgentPlatform.class.getClassLoader(),
					new Class<?>[] { AgentPlatform.class }, (proxy, method, args) -> forward(method, args));
		}

		private Object forward(Method method, Object[] args) throws Throwable {
			if ("runAgentFrom".equals(method.getName()) && args != null && args.length > 1
					&& args[1] instanceof ProcessOptions processOptions) {
				this.options = processOptions;
			}
			try {
				return (args == null) ? method.invoke(this.delegate) : method.invoke(this.delegate, args);
			}
			catch (InvocationTargetException ex) {
				throw ex.getCause();
			}
		}

	}

	/**
	 * The sensitivity control the four-way reach comparison cannot supply for itself: the
	 * five facts {@link #reach} reads are all settled before a planner is asked anything,
	 * so a runtime that ignored the planner outright would still print four identical
	 * reaches. The plan the platform forms does move with the choice — offline GOAP and
	 * SUPERVISOR plan the whole chain, UTILITY and HYBRID publish none — so the two
	 * readings are set against each other: plan differs, reach does not. A planner
	 * ignored end to end collapses the first and the leg fails.
	 * @throws IOException if the pack cannot be copied into the leg's own directory
	 */
	@Test
	void thePlannerReachesThePlatformAndAnswersDifferentlyWhileTheReachDoesNot() throws IOException {
		Map<String, PlannerType> handedOver = new LinkedHashMap<>();
		Map<String, List<String>> plannedByStrategy = new LinkedHashMap<>();
		Map<String, List<String>> grantedByStrategy = new LinkedHashMap<>();
		Map<String, Reach> byStrategy = new LinkedHashMap<>();

		for (String strategy : STRATEGIES) {
			this.plans.reset();
			RecordingPlatform recorder = new RecordingPlatform(this.platform);
			RuntimeCore core = new RuntimeCore(recorder.proxy());
			IngestedSource ingested = core
				.ingest(SpecSource.parse("folder:" + shipped(this.tmp, "plan-" + strategy)).resolve());
			core.run(ingested, GOAL, "carry the task through", strategy, TrustTier.HIGH);

			handedOver.put(strategy, recorder.options.getPlannerType());
			plannedByStrategy.put(strategy, this.plans.plannedActions());
			grantedByStrategy.put(strategy,
					ingested.agent().getActions().stream().map(com.embabel.agent.core.Action::getName).toList());
			byStrategy.put(strategy, reach(ingested, TrustTier.HIGH));
		}

		Map<String, PlannerType> toldToUse = new LinkedHashMap<>();
		STRATEGIES.forEach((strategy) -> toldToUse.put(strategy, PlannerType.valueOf(strategy)));
		assertThat(handedOver).as("each leg handed its own strategy to the call that starts a run, keyed by leg")
			.isEqualTo(toldToUse);

		assertThat(Set.copyOf(plannedByStrategy.values())).as("the plan is the planner's own answer, and it is not"
				+ " one answer under all four — so the identical reach below comes from an instrument that moves when"
				+ " the choice moves, and a run that ignored the planner end to end would fail here rather than pass"
				+ " on being a no-op")
			.hasSizeGreaterThan(1);
		assertThat(plannedByStrategy.values())
			.as("and at least one leg computed a plan rather than being refused"
					+ " before planning, so this is a planner doing work and not four runs stopping at the same gate")
			.anyMatch((actions) -> !actions.isEmpty());

		Reach first = byStrategy.get(STRATEGIES.get(0));
		for (Map.Entry<String, Reach> leg : byStrategy.entrySet()) {
			assertThat(leg.getValue())
				.as("%s offers what %s offers, planning differences and all", leg.getKey(), STRATEGIES.get(0))
				.isEqualTo(first);
		}

		for (Map.Entry<String, List<String>> leg : plannedByStrategy.entrySet()) {
			assertThat(leg.getValue()).as("%s reaches no step the deploy did not grant", leg.getKey())
				.isSubsetOf(grantedByStrategy.get(leg.getKey()));
		}

		System.out.println("[plan] " + plannedByStrategy);
	}

	/**
	 * A {@code @TestConfiguration} bean rather than a field: the platform fans process
	 * events to the {@code AgenticEventListener} beans in its context. Resettable because
	 * one booted context carries one listener across every leg.
	 */
	static final class PlanRecordings implements AgenticEventListener {

		private final List<String> planned = new CopyOnWriteArrayList<>();

		@Override
		public void onProcessEvent(AgentProcessEvent event) {
			if (event instanceof AgentProcessPlanFormulatedEvent formulated) {
				formulated.getPlan()
					.getActions()
					.stream()
					.map(com.embabel.plan.Action::getName)
					.forEach(this.planned::add);
			}
		}

		/**
		 * The action names planned since the last reset, in planning order, without
		 * repetitions.
		 * @return the names, empty when no plan was formed
		 */
		List<String> plannedActions() {
			return List.copyOf(new LinkedHashSet<>(this.planned));
		}

		void reset() {
			this.planned.clear();
		}

	}

	@TestConfiguration
	static class PlanRecordingsConfiguration {

		@Bean
		PlanRecordings planRecordings() {
			return new PlanRecordings();
		}

	}

}
