/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.tools.coding;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.embabel.agent.core.ToolGroup;

import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;

/**
 * What this addon did with the configuration it was given, as one line an operator can
 * read without inferring it from the absence of tool calls.
 *
 * <p>
 * The distinction carrying the design is between <b>off</b> and <b>unknown</b>: a group
 * the deployment switched off and a group this module never heard of look identical to a
 * run that was offered nothing, and they call for different fixes. Hence four buckets
 * rather than two, plus {@link #unknownSwitches()} and {@link #unrecognizedPresets()} so
 * a typo'd name is reported by name instead of registering nothing in silence.
 *
 * <p>
 * Two claims come from the bean registry rather than the switches, because only the
 * registry says what a run can resolve: {@link #notOurs()} lists roles that arrived with
 * no switch of ours, and {@link #shadowedByUs()} names a role a second claimant also
 * answers, since the resolver takes the first group whose role matches and the other is
 * shadowed rather than absent.
 *
 * @author Ivan Rodriguez
 */
public final class CodingToolsBootReport {

	/** The switch suffix every group's gate reads. */
	static final String ENABLED_SUFFIX = ".enabled";

	/** The property prefix every group's switch sits under. */
	static final String PREFIX = "smith.tools.";

	/**
	 * This module's {@code ToolGroup} bean names, which tells our roles from roles that
	 * arrived elsewhere.
	 */
	static final Set<String> OUR_BEANS = Set.of("fileToolGroup", "shellToolGroup");

	/**
	 * This module's {@code List<ToolGroup>} provider bean, whose composed roles are also
	 * ours; omit it and they read as somebody else's work. Upstream's provider is absent
	 * from the set on purpose.
	 */
	static final Set<String> OUR_PROVIDER_BEANS = Set.of("exposedToolGroups");

	/**
	 * Upstream's operator-authored roles, each an MCP-backed group over whatever servers
	 * it holds.
	 */
	static final String UPSTREAM_INCLUDES_PREFIX = "embabel.agent.platform.tools.includes.";

	/**
	 * Each group this addon can register, and whether it registers with nothing
	 * configured.
	 */
	static final Map<String, Boolean> DOCUMENTED_DEFAULTS = Map.of(CodingToolGroups.FILE_ROLE, Boolean.TRUE,
			CodingToolGroups.SHELL_ROLE, Boolean.FALSE);

	private final List<String> registeredByDefault;

	private final List<String> switchedOn;

	private final List<String> switchedOff;

	private final List<String> offByDefault;

	private final Map<String, String> unknownSwitches;

	private final List<String> notOurs;

	private final Map<String, String> shadowedByUs;

	private final Map<String, String> decidedBy;

	private final List<String> unrecognizedPresets;

	private CodingToolsBootReport(List<String> registeredByDefault, List<String> switchedOn, List<String> switchedOff,
			List<String> offByDefault, Map<String, String> unknownSwitches, List<String> notOurs,
			Map<String, String> shadowedByUs, Map<String, String> decidedBy, List<String> unrecognizedPresets) {
		this.registeredByDefault = registeredByDefault;
		this.switchedOn = switchedOn;
		this.switchedOff = switchedOff;
		this.offByDefault = offByDefault;
		this.unknownSwitches = unknownSwitches;
		this.notOurs = notOurs;
		this.shadowedByUs = shadowedByUs;
		this.decidedBy = decidedBy;
		this.unrecognizedPresets = unrecognizedPresets;
	}

	/**
	 * Classify every switch the environment carries, with nothing registered to read.
	 * @param environment the environment the context was built with
	 * @return the report, whose two registry-derived answers are empty
	 */
	public static CodingToolsBootReport from(Environment environment) {
		return from(environment, Map.of(), Map.of());
	}

	/**
	 * Classify every switch, and every group the context registered as a bean of its own.
	 * @param environment the environment the context was built with
	 * @param registered the {@code ToolGroup} beans by bean name, which separates our
	 * roles from the rest
	 * @return the report
	 */
	public static CodingToolsBootReport from(Environment environment, Map<String, ToolGroup> registered) {
		return from(environment, registered, Map.of());
	}

	/**
	 * Classify every switch, and every group the context can answer with, individual or
	 * provider-supplied.
	 * @param environment the environment the context was built with
	 * @param registered the {@code ToolGroup} beans by bean name
	 * @param providerGroups the {@code List<ToolGroup>} beans by bean name, read for
	 * their roles only — asking a group for its tools would make an MCP-backed one shake
	 * hands with its server at start-up
	 * @return the report
	 */
	public static CodingToolsBootReport from(Environment environment, Map<String, ToolGroup> registered,
			Map<String, List<ToolGroup>> providerGroups) {
		List<String> registeredByDefault = new ArrayList<>();
		List<String> switchedOn = new ArrayList<>();
		List<String> switchedOff = new ArrayList<>();
		List<String> offByDefault = new ArrayList<>();
		Map<String, String> decidedBy = new TreeMap<>();
		for (Map.Entry<String, Boolean> documented : DOCUMENTED_DEFAULTS.entrySet()) {
			String group = documented.getKey();
			Boolean switched = configured(environment, group);
			if (switched == null) {
				decidedBy.put(group, "no switch set (documented default)");
				(documented.getValue() ? registeredByDefault : offByDefault).add(group);
			}
			else {
				decidedBy.put(group, decidedBySource(environment, group));
				(switched ? switchedOn : switchedOff).add(group);
			}
		}
		List<String> ours = new ArrayList<>(registeredByDefault);
		ours.addAll(switchedOn);
		List<ToolGroup> others = new ArrayList<>();
		registered.forEach((beanName, group) -> {
			if (!OUR_BEANS.contains(beanName)) {
				others.add(group);
			}
		});
		providerGroups.forEach((beanName, groups) -> {
			if (!OUR_PROVIDER_BEANS.contains(beanName)) {
				others.addAll(groups);
			}
		});
		return new CodingToolsBootReport(ordered(registeredByDefault), ordered(switchedOn), ordered(switchedOff),
				ordered(offByDefault), unknownSwitches(environment), notOurs(others, ours),
				shadowed(environment, ours, others), decidedBy, unrecognizedPresets(environment));
	}

	/**
	 * The groups that registered because nothing said otherwise.
	 * @return the role names registered by default
	 */
	public List<String> registeredByDefault() {
		return this.registeredByDefault;
	}

	/**
	 * The groups a property turned on.
	 * @return the role names switched on
	 */
	public List<String> switchedOn() {
		return this.switchedOn;
	}

	/**
	 * The groups a property turned off — a different answer from "never heard of it".
	 * @return the role names switched off
	 */
	public List<String> switchedOff() {
		return this.switchedOff;
	}

	/**
	 * The groups that are off unless asked, and were not asked.
	 * @return the role names off by default
	 */
	public List<String> offByDefault() {
		return this.offByDefault;
	}

	/**
	 * {@code smith.tools.<group>.enabled} properties naming a group this module has no
	 * recipe for.
	 * @return property name to the value it carries
	 */
	public Map<String, String> unknownSwitches() {
		return this.unknownSwitches;
	}

	/**
	 * Roles this context can answer that this addon did not register. Presence without a
	 * switch reads as presence, which is the only honest way to report {@code math}: it
	 * is upstream's own bean.
	 * @return the role names, sorted, empty when every group in the registry is ours
	 */
	public List<String> notOurs() {
		return this.notOurs;
	}

	/**
	 * Roles this addon registered that upstream's includes map also names. Ours is the
	 * group a step resolves against, so the other claimant is shadowed rather than
	 * absent.
	 * @return role name to the shadowed source, in role order
	 */
	public Map<String, String> shadowedByUs() {
		return this.shadowedByUs;
	}

	/**
	 * Which source decided each group — the question a preset makes unavoidable. The
	 * answer asks the environment where the value came from rather than deciding again
	 * where it would have come from, so it is not a second precedence rule.
	 * @return group name to the source that decided it, in group order
	 */
	public Map<String, String> decidedBy() {
		return this.decidedBy;
	}

	/**
	 * The preset asked for that this addon defines nothing under. Nothing was applied, so
	 * there is no half-applied state to describe — the preset-shaped version of
	 * {@link #unknownSwitches()}.
	 * @return one entry per unrecognised preset name, empty when none was asked for or
	 * the name was known
	 */
	public List<String> unrecognizedPresets() {
		return this.unrecognizedPresets;
	}

	/**
	 * This addon's groups that registered nothing, each with the reason.
	 * @return one entry per silent group, as {@code role: reason}
	 */
	public List<String> registeredNothing() {
		List<String> silent = new ArrayList<>();
		this.switchedOff.forEach((role) -> silent.add(role + ": disabled by configuration"));
		this.offByDefault.forEach((role) -> silent.add(role + ": off by default, nothing asked for it"));
		return silent;
	}

	/**
	 * The one-line form, for the log line the start-up prints.
	 * @return the report as text
	 */
	public String describe() {
		StringBuilder line = new StringBuilder("coding addon: ");
		line.append("ours by default ").append(roles(this.registeredByDefault));
		line.append(", ours switched on ").append(roles(this.switchedOn));
		line.append(", ours disabled by configuration ").append(roles(this.switchedOff));
		line.append(", ours off by default ").append(roles(this.offByDefault));
		line.append(", registered nothing from ").append(roles(registeredNothing()));
		line.append(", not ours ").append(roles(this.notOurs));
		line.append(", ours shadowing ").append(this.shadowedByUs);
		line.append(", decided by ").append(this.decidedBy);
		if (!this.unknownSwitches.isEmpty()) {
			line.append(", switches naming no group this addon contains: ").append(this.unknownSwitches);
		}
		if (!this.unrecognizedPresets.isEmpty()) {
			line.append(", presets naming no group this addon contains: ").append(this.unrecognizedPresets);
		}
		return line.toString();
	}

	@Override
	public String toString() {
		return describe();
	}

	private static String roles(List<String> names) {
		return names.isEmpty() ? "[none]" : names.toString();
	}

	// Deliberately the comparison Spring applies rather than a reading of what the
	// operator meant:
	// OnPropertyCondition matches havingValue="true" with equalsIgnoreCase, so a value it
	// rejects has to
	// read as off here too — calling "on" or "1" switched on would name a group no run
	// can resolve.
	private static Boolean configured(Environment environment, String group) {
		String property = PREFIX + group + ENABLED_SUFFIX;
		String value = environment.getProperty(property);
		if (value == null) {
			return null;
		}
		return value.equalsIgnoreCase("true");
	}

	// Sources are read in environment order and the first carrying the switch wins, which
	// is what makes this
	// a report rather than a second precedence rule. A preset's source sits below every
	// source the
	// deployment owns, so a deployment that set the switch is found first.
	private static String decidedBySource(Environment environment, String group) {
		String property = PREFIX + group + ENABLED_SUFFIX;
		if (environment instanceof ConfigurableEnvironment configurable) {
			for (PropertySource<?> source : configurable.getPropertySources()) {
				if (!(source instanceof EnumerablePropertySource<?> enumerable) || !carries(enumerable, property)) {
					continue;
				}
				return ToolGroupPresets.SOURCE_NAME.equals(source.getName())
						? "preset '" + preset(environment) + "' (" + ToolGroupPresets.PRESET_PROPERTY + ")"
						: "switch '" + property + "' from source '" + source.getName() + "'";
			}
		}
		// A value the beans resolved that no enumerable source will admit to; naming the
		// preset here would
		// be a guess about a source this scan could not read.
		return "a property source this scan cannot read";
	}

	// Either spelling a container leaves the property name in: dotted, or with
	// underscores standing in.
	private static boolean carries(EnumerablePropertySource<?> enumerable, String property) {
		for (String name : enumerable.getPropertyNames()) {
			if (name.equalsIgnoreCase(property) || name.replace('_', '.').equalsIgnoreCase(property)) {
				return true;
			}
		}
		return false;
	}

	private static String preset(Environment environment) {
		return environment.getProperty(ToolGroupPresets.PRESET_PROPERTY, "").trim().toLowerCase();
	}

	// No half-applied state to describe: nothing was written under a name this addon does
	// not know.
	private static List<String> unrecognizedPresets(Environment environment) {
		String asked = preset(environment);
		if (asked.isEmpty() || ToolGroupPresets.named(asked).isPresent()) {
			return List.of();
		}
		return List.of(asked + ": this addon defines no such preset, so nothing here was applied under it; the "
				+ "presets it defines are " + ToolGroupPresets.names());
	}

	// Subtracting our roles leaves the honest remainder: a group sharing a role with ours
	// is already named
	// by shadowedByUs(), so everything left is somebody else's — which is how math reads.
	private static List<String> notOurs(List<ToolGroup> others, List<String> ours) {
		Set<String> roles = new TreeSet<>();
		others.forEach((group) -> roles.add(group.getMetadata().getRole()));
		ours.forEach(roles::remove);
		return new ArrayList<>(roles);
	}

	// The claim comes from the registry, not the property: a deployment can carry the
	// property with nothing on
	// the classpath to act on it, and calling that a shadow reports a collision no run
	// can observe.
	private static Map<String, String> shadowed(Environment environment, List<String> ours, List<ToolGroup> others) {
		Map<String, String> claims = new LinkedHashMap<>();
		for (String role : new TreeSet<>(ours)) {
			ToolGroup claimant = others.stream()
				.filter((group) -> role.equals(group.getMetadata().getRole()))
				.findFirst()
				.orElse(null);
			if (claimant == null) {
				continue;
			}
			String upstream = includesProperty(environment, role);
			claims.put(role,
					(upstream != null) ? upstream + " (MCP-backed, built by upstream from its includes map)"
							: "a group from provider '" + claimant.getMetadata().getProvider() + "' named '"
									+ claimant.getMetadata().getName() + "'");
		}
		return claims;
	}

	/**
	 * The property that makes upstream claim a role, if any does.
	 * @param environment the environment to scan
	 * @param role the role this addon registered
	 * @return the property name, or {@code null} when nothing claims the role from there
	 */
	private static String includesProperty(Environment environment, String role) {
		String prefix = UPSTREAM_INCLUDES_PREFIX + role + ".";
		if (!(environment instanceof ConfigurableEnvironment configurable)) {
			return null;
		}
		for (PropertySource<?> source : configurable.getPropertySources()) {
			if (!(source instanceof EnumerablePropertySource<?> enumerable)) {
				continue;
			}
			for (String name : enumerable.getPropertyNames()) {
				if (name.regionMatches(true, 0, prefix, 0, prefix.length())) {
					return name;
				}
			}
		}
		return null;
	}

	/**
	 * Every {@code smith.tools.<group>.enabled} in the environment naming a group this
	 * addon does not contain. Both spellings are checked — {@code smith.tools.x.enabled}
	 * and the {@code SMITH_TOOLS_X_ENABLED} a container sets — because a switch an
	 * operator believes they made is worth naming whatever form they made it in.
	 * @param environment the environment to scan
	 * @return property name to value, in the order the sources carry them
	 */
	private static Map<String, String> unknownSwitches(Environment environment) {
		Map<String, String> unknown = new LinkedHashMap<>();
		if (!(environment instanceof ConfigurableEnvironment configurable)) {
			// Nothing enumerable to scan; the switches this addon owns were still
			// classified
			// above, which is the half the report cannot do without.
			return unknown;
		}
		for (PropertySource<?> source : configurable.getPropertySources()) {
			if (!(source instanceof EnumerablePropertySource<?> enumerable)) {
				continue;
			}
			for (String name : enumerable.getPropertyNames()) {
				String group = groupOf(name);
				if (group == null || DOCUMENTED_DEFAULTS.containsKey(group)) {
					continue;
				}
				Object value = enumerable.getProperty(name);
				unknown.putIfAbsent(name, String.valueOf(value));
			}
		}
		return unknown;
	}

	/**
	 * The group a property name claims to switch, if it is a group switch at all.
	 * @param name the property name as its source carries it
	 * @return the group name, lower-cased, or {@code null} for anything else
	 */
	private static String groupOf(String name) {
		String flat = name.replace('_', '.');
		if (!flat.regionMatches(true, 0, PREFIX, 0, PREFIX.length()) || !flat.regionMatches(true,
				flat.length() - ENABLED_SUFFIX.length(), ENABLED_SUFFIX, 0, ENABLED_SUFFIX.length())) {
			return null;
		}
		String group = flat.substring(PREFIX.length(), flat.length() - ENABLED_SUFFIX.length());
		return (group.isEmpty() || group.contains(".")) ? null : group.toLowerCase();
	}

	/**
	 * A category in a stable order, so a boot's report does not depend on the order the
	 * documented map happens to iterate.
	 * @param names the names as classified
	 * @return the same names, sorted
	 */
	private static List<String> ordered(List<String> names) {
		return new ArrayList<>(new TreeSet<>(names));
	}

}
