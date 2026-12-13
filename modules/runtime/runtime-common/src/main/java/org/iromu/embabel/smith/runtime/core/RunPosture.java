/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import com.embabel.agent.api.tool.config.ToolLoopConfiguration;
import com.embabel.agent.core.Budget;
import com.embabel.agent.spi.loop.AutoCorrectionPolicy;
import com.embabel.agent.spi.support.guardrails.GlobalGuardRailsRegistry;
import org.iromu.embabel.smith.specformat.model.AgentSpec;

import org.springframework.core.env.Environment;

public final class RunPosture {

	/** The property naming the class that checks what the user sent. */
	public static final String USER_INPUT_GUARDRAIL_PROPERTY = "embabel.agent.guardrails.user-input";

	/** The property naming the class that checks what the model said. */
	public static final String ASSISTANT_MESSAGE_GUARDRAIL_PROPERTY = "embabel.agent.guardrails.assistant-message";

	/**
	 * Whether a named guardrail class that cannot be instantiated stops the boot or is
	 * swallowed.
	 */
	public static final String GUARDRAIL_FAIL_ON_ERROR_PROPERTY = "embabel.agent.guardrails.fail-on-error";

	/**
	 * Retry count for a model naming a tool that was not offered, bound on a bean the
	 * platform enables itself.
	 */
	public static final String TOOL_NOT_FOUND_RETRIES_PROPERTY = "embabel.agent.platform.toolloop.tool-not-found.max-retries";

	/**
	 * On 1.5.4 this is the wrong knob — nothing on the classpath reads it. See
	 * {@link #toolLoopLine}.
	 */
	public static final String TOOL_LOOP_CEILING_PROPERTY = "embabel.agent.platform.toolloop.max-iterations";

	private static final TrustTierPolicy POLICY = new TrustTierPolicy();

	private RunPosture() {
	}

	public static Configured configuredGuardrails(Environment environment) {
		return configured(environment, null);
	}

	public static Configured configured(Environment environment, ToolLoopConfiguration toolLoop) {
		return new Configured(names(environment.getProperty(USER_INPUT_GUARDRAIL_PROPERTY, "")),
				names(environment.getProperty(ASSISTANT_MESSAGE_GUARDRAIL_PROPERTY, "")),
				environment.getProperty(GUARDRAIL_FAIL_ON_ERROR_PROPERTY, boolean.class, false), toolLoop(toolLoop));
	}

	public static ToolLoop toolLoop(ToolLoopConfiguration toolLoop) {
		if (toolLoop == null) {
			return null;
		}
		return new ToolLoop(toolLoop.getMaxIterations(), toolLoop.getToolNotFound().getMaxRetries());
	}

	public static List<String> lines(IngestedSource ingested, TrustTier tier, Budget budget, Configured configured) {
		List<String> lines = new ArrayList<>();
		lines.add("Posture: tier " + tier + ", whose tool-group allowlist is " + allowed(tier) + ".");
		lines.add(declared(ingested.packs(), tier));
		lines.add(exclusions(ingested));
		lines.add(guardrails(configured));
		lines.add(budget(budget));
		lines.add(toolLoopLine((configured != null) ? configured.toolLoop() : null));
		return List.copyOf(lines);
	}

	private static String declared(List<AgentSpec> packs, TrustTier tier) {
		Set<String> declared = new TreeSet<>();
		packs.forEach((pack) -> declared.addAll(POLICY.declaredToolGroups(pack)));
		if (declared.isEmpty()) {
			return "Posture: these packs declare no tool groups, so the tier gates nothing in them;"
					+ " the run's reach is the platform's own default set.";
		}
		Set<String> refused = new TreeSet<>();
		declared.stream().filter((role) -> !tier.allows(role)).forEach(refused::add);
		Set<String> admitted = new TreeSet<>(declared);
		admitted.removeAll(refused);
		return "Posture: these packs declare tool groups " + declared + "; this tier admits " + admitted
				+ (refused.isEmpty() ? " and refuses nothing."
						: " and refuses " + refused + ", which no step" + " in these packs may run under this tier.");
	}

	private static String exclusions(IngestedSource ingested) {
		if (ingested.excluded().isEmpty()) {
			return "Posture: no pack was read from the source and left out.";
		}
		List<String> named = ingested.excluded()
			.stream()
			.map((pack) -> pack.name() + " (goal " + pack.goalName() + ")")
			.toList();
		return "Posture: " + named.size() + " pack(s) read from the source but not deployed: " + named
				+ " — a goal they would have exported is unreachable for a reason that is not the plan.";
	}

	private static String guardrails(Configured configured) {
		Set<String> installed = new TreeSet<>();
		installed.addAll(userInputRails());
		installed.addAll(assistantRails());
		StringBuilder line = new StringBuilder(
				"Posture: guardrails actually checking this run, from the platform's" + " registry: user-input ")
			.append(userInputRails())
			.append(", assistant-message ")
			.append(assistantRails())
			.append("; the registry holds ")
			.append(installed.isEmpty() ? "nothing" : installed.size() + " rail(s)")
			.append(".");
		if (configured == null) {
			return line.append(" Which class names this host was configured with was not passed to the run service.")
				.toString();
		}
		List<String> named = configured.named();
		Set<String> namedButAbsent = new TreeSet<>(named);
		namedButAbsent.removeAll(installed);
		line.append(" This boot named ")
			.append(named.isEmpty() ? "no guardrail class" : named)
			.append(configured.failOnError() ? " and a name that cannot be instantiated fails the boot,"
					: " and a name that cannot be instantiated is swallowed, leaving the run checking nothing,")
			.append(namedButAbsent.isEmpty() ? " which is the whole list of what is checking this run"
					: " and " + namedButAbsent + " is configured and NOT checking this run")
			.append(".");
		return line.toString();
	}

	// Only the retry count is a knob this host turns; on 1.5.4 the ceiling comes from
	// LlmInteraction and
	// TOOL_LOOP_CEILING_PROPERTY has no reader, so name the ceiling as the platform's own
	// or a slow step gets
	// blamed on the wrong bound.
	private static String toolLoopLine(ToolLoop loop) {
		if (loop == null) {
			return "Posture: no tool-loop bean reached this run service, so the tool-loop ceiling and the"
					+ " tool-not-found retry count are not named here. The properties that would set them are "
					+ TOOL_LOOP_CEILING_PROPERTY + " and " + TOOL_NOT_FOUND_RETRIES_PROPERTY
					+ ", and the ceiling that bites is the platform's own, so a run it stops arrives as its"
					+ " effect, not as a named bound.";
		}
		String whence = (loop.toolNotFoundRetries() == AutoCorrectionPolicy.DEFAULT_MAX_RETRIES)
				? "the platform's own default, unchanged" : "not the platform's default of "
						+ AutoCorrectionPolicy.DEFAULT_MAX_RETRIES + " but a number this boot moved";
		return "Posture: the platform's tool-loop bean says a step's tool loop stops at " + loop.maxIterations()
				+ " iterations and a tool the model named that was not offered gets " + loop.toolNotFoundRetries()
				+ " correction round(s) first, " + whence + ". Only the second is a number this host sets:" + " "
				+ TOOL_NOT_FOUND_RETRIES_PROPERTY + " reaches the loop, while the ceiling comes from"
				+ " LlmInteraction and " + TOOL_LOOP_CEILING_PROPERTY + " has no reader on 1.5.4 — so a run the"
				+ " ceiling stops arrives as its effect, not as a named bound.";
	}

	private static String budget(Budget budget) {
		String numbers = "cost " + String.format(Locale.ROOT, "%.2f", budget.getCost()) + ", " + budget.getActions()
				+ " actions, " + budget.getTokens() + " tokens";
		String whence = (budget == Budget.DEFAULT)
				? "the platform's own defaults, unchanged, because nothing was written down"
				: "stated by this boot, so these are the numbers it was told to enforce";
		return "Posture: the platform will stop this run at " + numbers + " — " + whence + ".";
	}

	private static Set<String> userInputRails() {
		return rails(GlobalGuardRailsRegistry.Companion.getUserInputGuardRails());
	}

	private static Set<String> assistantRails() {
		return rails(GlobalGuardRailsRegistry.Companion.getAssistantMessageGuardRails());
	}

	// Class names, the form the configured names are written in, so the two lists
	// compare.
	private static Set<String> rails(List<?> rails) {
		Set<String> names = new TreeSet<>();
		rails.forEach((rail) -> names.add(rail.getClass().getName()));
		return names;
	}

	private static Set<String> allowed(TrustTier tier) {
		return new TreeSet<>(tier.allowedToolGroups());
	}

	private static List<String> names(String csv) {
		if (csv == null || csv.isBlank()) {
			return List.of();
		}
		return Arrays.stream(csv.split(",")).map(String::trim).filter((name) -> !name.isEmpty()).toList();
	}

	public record Configured(List<String> userInput, List<String> assistantMessage, boolean failOnError,
			ToolLoop toolLoop) {

		public Configured {
			userInput = List.copyOf(userInput);
			assistantMessage = List.copyOf(assistantMessage);
		}

		/**
		 * Every class name this boot was given, both lists together.
		 * @return the names
		 */
		public List<String> named() {
			List<String> all = new ArrayList<>(this.userInput);
			all.addAll(this.assistantMessage);
			return List.copyOf(all);
		}
	}

	public record ToolLoop(int maxIterations, int toolNotFoundRetries) {
	}

}
