/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.iromu.embabel.smith.studio.storage.StorageBinding;
import org.iromu.embabel.smith.studio.storage.StorageContext;
import org.iromu.embabel.smith.studio.storage.entity.AgentSpecEntity;
import org.iromu.embabel.smith.studio.storage.entity.AgentSpecFileEntity;
import org.iromu.embabel.smith.studio.storage.entity.AgentSpecFileEntityId;
import org.iromu.embabel.smith.studio.storage.entity.DiscoveryEntity;
import org.iromu.embabel.smith.studio.storage.entity.MultiAgentSpecEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * The durable store for generated agent specs and discovery history. A saved spec is one
 * row keyed by {@code (name, version)} whose {@code content} is the {@link AgentSpec}
 * serialized as JSON, so each version of a spec is kept, and a bare name means the spec's
 * highest version. When no database is bound, mutating operations and loads report
 * "storage not configured" while the listings return an empty list.
 *
 * @author Ivan Rodriguez
 */
public class ProcessStore {

	private static final Logger log = LoggerFactory.getLogger(ProcessStore.class);

	private final StorageContext storage;

	private final ObjectMapper json = JsonMapper.builder()
		.changeDefaultPropertyInclusion((incl) -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	public ProcessStore(StorageContext storage) {
		this.storage = storage;
	}

	/**
	 * Saves the spec at the version its artifact declares, as the row for that
	 * {@code (name, version)}: republishing a version updates it, a new version adds a
	 * row. A spec declaring no version is stored at
	 * {@link AgentSpecEntity#DEFAULT_VERSION}.
	 * @param spec the agent spec to save.
	 * @return the saved spec's listing record.
	 */
	public AgentSpecRecord saveAgentSpec(AgentSpec spec) {
		String name = requireName(spec);
		StorageBinding b = this.storage.requireMain();
		return b.tx().execute((status) -> {
			AgentSpecEntity e = new AgentSpecEntity();
			e.setName(name);
			e.setVersion(storedVersion(spec));
			e.setGoal((spec.goal() == null) ? null : spec.goal().name());
			e.setSteps(spec.steps().size());
			e.setSavedAt(Instant.now());
			e.setContent(toJson(spec));
			b.specs().save(e);
			return new AgentSpecRecord(name, e.getGoal(), e.getSteps(), e.getSavedAt().toString());
		});
	}

	/**
	 * Saves the spec when a database is bound, and records nothing when none is — the
	 * entry point for a caller that must not fail because storage was never configured.
	 * @param spec the agent spec to save.
	 * @return the saved spec's listing record, or {@code null} when no database is bound.
	 */
	public AgentSpecRecord saveAgentSpecWhenConfigured(AgentSpec spec) {
		if (!this.storage.isBound()) {
			return null;
		}
		return saveAgentSpec(spec);
	}

	/**
	 * The saved specs, most recently saved first. A name held at several versions is
	 * listed once, by its highest version, so the listing agrees with
	 * {@link #loadAgentSpec(String)}.
	 * @return the saved specs.
	 */
	public List<AgentSpecRecord> listAgentSpecs() {
		StorageBinding b = this.storage.main();
		if (b == null) {
			return List.of();
		}
		List<AgentSpecEntity> entities = b.tx().execute((status) -> b.specs().findAll());
		return highestPerName(entities, AgentSpecEntity::getName, AgentSpecEntity::getVersion).stream()
			.map((e) -> new AgentSpecRecord(e.getName(), e.getGoal(), e.getSteps(),
					(e.getSavedAt() == null) ? "" : e.getSavedAt().toString()))
			.sorted(Comparator.comparing(ProcessStore.AgentSpecRecord::savedAt).reversed())
			.toList();
	}

	/**
	 * Loads a saved spec by name, sanitized like the save path, resolving it to its
	 * highest version, or {@code null} when no such spec is stored.
	 * @param name the spec name to load.
	 * @return the stored agent spec, or {@code null} when no such spec is stored.
	 */
	public AgentSpec loadAgentSpec(String name) {
		StorageBinding b = this.storage.requireMain();
		String key = sanitize(name);
		// No derived query: the ANTLR parser a finder would need is shadowed on this
		// classpath (see AgentSpecRepository), so the rows are fetched and narrowed here.
		List<AgentSpecEntity> rows = b.tx()
			.execute((status) -> b.specs().findAll().stream().filter((row) -> key.equals(row.getName())).toList());
		if (rows.isEmpty()) {
			return null;
		}
		return fromJson(
				highestPerName(rows, AgentSpecEntity::getName, AgentSpecEntity::getVersion).get(0).getContent());
	}

	/**
	 * Replaces every file stored for a spec with the given set. This is the import path's
	 * write: a spec's {@code skills/} files are whatever the import captured, so a
	 * re-import replaces the previous set rather than merging into it. A spec whose files
	 * are keyed by name keeps them across spec versions, matching
	 * {@link #loadAgentSpec(String)}'s bare-name rule.
	 * @param specName the spec the files belong to.
	 * @param files the files to store, each keyed by its path within the spec.
	 */
	public void saveAgentSpecFiles(String specName, Map<String, String> files) {
		String name = sanitize(specName);
		StorageBinding b = this.storage.requireMain();
		b.tx().executeWithoutResult((status) -> {
			List<AgentSpecFileEntity> existing = b.specFiles()
				.findAll()
				.stream()
				.filter((e) -> name.equals(e.getSpecName()))
				.toList();
			if (!existing.isEmpty()) {
				b.specFiles().deleteAll(existing);
			}
			for (Map.Entry<String, String> entry : files.entrySet()) {
				b.specFiles().save(fileRow(name, entry.getKey(), entry.getValue()));
			}
		});
	}

	/**
	 * The files stored for a spec, each keyed by its path within the spec, ordered by
	 * path. An empty map means the spec carries no stored skill files — either it was
	 * imported without a {@code skills/} folder or none was captured.
	 * @param specName the spec to read.
	 * @return the spec's files, path-ordered; empty when it has none.
	 */
	public Map<String, String> loadAgentSpecFiles(String specName) {
		StorageBinding b = this.storage.requireMain();
		String name = sanitize(specName);
		List<AgentSpecFileEntity> rows = b.tx()
			.execute((status) -> b.specFiles().findAll().stream().filter((e) -> name.equals(e.getSpecName())).toList());
		Map<String, String> files = new TreeMap<>();
		for (AgentSpecFileEntity row : rows) {
			files.put(row.getPath(), row.getContent());
		}
		return files;
	}

	/**
	 * Stores one file for a spec, replacing any file already stored at that path. The
	 * editor path's write: a single file edited in the studio is saved on its own,
	 * leaving the rest of the spec's files untouched.
	 * @param specName the spec the file belongs to.
	 * @param path the file's path within the spec, e.g. {@code skills/repo-map/SKILL.md}.
	 * @param content the file's new text.
	 */
	public void saveAgentSpecFile(String specName, String path, String content) {
		String name = sanitize(specName);
		StorageBinding b = this.storage.requireMain();
		b.tx().executeWithoutResult((status) -> {
			AgentSpecFileEntity row = b.specFiles()
				.findById(new AgentSpecFileEntityId(name, path))
				.orElseGet(AgentSpecFileEntity::new);
			row.setSpecName(name);
			row.setPath(path);
			row.setContent(content);
			row.setUpdatedAt(Instant.now());
			b.specFiles().save(row);
		});
	}

	private static AgentSpecFileEntity fileRow(String specName, String path, String content) {
		AgentSpecFileEntity e = new AgentSpecFileEntity();
		e.setSpecName(specName);
		e.setPath(path);
		e.setContent(content);
		e.setUpdatedAt(Instant.now());
		return e;
	}

	/**
	 * Saves the multi-agent-spec at the version its manifest declares, as the row for
	 * that {@code (name, version)}: republishing a version updates it, a new version adds
	 * a row. A multi-agent specification declaring no version is stored at
	 * {@link AgentSpecEntity#DEFAULT_VERSION}. Its name is the manifest's {@code process}
	 * key, sanitized exactly like a spec name.
	 * @param spec the multi-agent-spec to save.
	 * @return the saved multi-agent-spec's listing record.
	 */
	public MultiAgentSpecRecord saveMultiAgentSpec(MultiAgentSpec spec) {
		String name = requireMultiAgentSpecName(spec);
		StorageBinding b = this.storage.requireMain();
		return b.tx().execute((status) -> {
			MultiAgentSpecEntity e = new MultiAgentSpecEntity();
			e.setName(name);
			e.setVersion(storedMultiAgentSpecVersion(spec));
			e.setAgentCount(spec.agents().size());
			e.setSavedAt(Instant.now());
			e.setContent(toJson(spec));
			b.multiAgentSpecs().save(e);
			return new MultiAgentSpecRecord(name, e.getAgentCount(), e.getSavedAt().toString());
		});
	}

	/**
	 * Loads a saved multi-agent-spec by name, sanitized like the save path, resolving it
	 * to its highest version, or {@code null} when no such multi-agent-spec is stored.
	 * @param name the multi-agent-spec name to load.
	 * @return the stored multi-agent-spec, or {@code null} when no such multi-agent-spec
	 * is stored.
	 */
	public MultiAgentSpec loadMultiAgentSpec(String name) {
		StorageBinding b = this.storage.requireMain();
		String key = sanitize(name);
		// No derived query: the ANTLR parser a finder would need is shadowed on this
		// classpath (see MultiAgentSpecRepository), so the rows are fetched and narrowed
		// here.
		List<MultiAgentSpecEntity> rows = b.tx()
			.execute((status) -> b.multiAgentSpecs()
				.findAll()
				.stream()
				.filter((row) -> key.equals(row.getName()))
				.toList());
		if (rows.isEmpty()) {
			return null;
		}
		return multiAgentSpecFromJson(
				highestPerName(rows, MultiAgentSpecEntity::getName, MultiAgentSpecEntity::getVersion).get(0)
					.getContent());
	}

	/**
	 * The saved multi-agent-specs, most recently saved first. A name held at several
	 * versions is listed once, by its highest version, so the listing agrees with
	 * {@link #loadMultiAgentSpec(String)}.
	 * @return the saved multi-agent-specs.
	 */
	public List<MultiAgentSpecRecord> listMultiAgentSpecs() {
		StorageBinding b = this.storage.main();
		if (b == null) {
			return List.of();
		}
		List<MultiAgentSpecEntity> entities = b.tx().execute((status) -> b.multiAgentSpecs().findAll());
		return highestPerName(entities, MultiAgentSpecEntity::getName, MultiAgentSpecEntity::getVersion).stream()
			.map((e) -> new MultiAgentSpecRecord(e.getName(), e.getAgentCount(),
					(e.getSavedAt() == null) ? "" : e.getSavedAt().toString()))
			.sorted(Comparator.comparing(MultiAgentSpecRecord::savedAt).reversed())
			.toList();
	}

	/**
	 * The saved specs — agent specs and multi-agent-specs alike — in one listing, each
	 * entry carrying the goal name, step count, agent count and skill count a selector
	 * shows. The counts are derived from the stored content, and a name held at several
	 * versions is listed once, by its highest version, so the listing agrees with
	 * {@link #loadAgentSpec(String)} and {@link #loadMultiAgentSpec(String)}. A row whose
	 * content no longer parses is left out rather than failing the whole listing.
	 * @return the saved specs, most recently saved first.
	 */
	public List<StoredSpecInfo> listSpecs() {
		StorageBinding b = this.storage.main();
		if (b == null) {
			return List.of();
		}
		List<StoredSpecInfo> specs = new ArrayList<>();
		List<AgentSpecEntity> specRows = b.tx().execute((status) -> b.specs().findAll());
		for (AgentSpecEntity e : highestPerName(specRows, AgentSpecEntity::getName, AgentSpecEntity::getVersion)) {
			AgentSpec spec;
			try {
				spec = fromJson(e.getContent());
			}
			catch (RuntimeException ex) {
				log.warn("Stored spec {} could not be parsed for the listing", e.getName(), ex);
				continue;
			}
			specs.add(new StoredSpecInfo(e.getName(), StoredSpecInfo.SPEC, goalNameOf(spec.goal()), spec.steps().size(),
					1, skillCountOf(spec), savedAtOf(e.getSavedAt())));
		}
		List<MultiAgentSpecEntity> agentsRows = b.tx().execute((status) -> b.multiAgentSpecs().findAll());
		for (MultiAgentSpecEntity e : highestPerName(agentsRows, MultiAgentSpecEntity::getName,
				MultiAgentSpecEntity::getVersion)) {
			MultiAgentSpec spec;
			try {
				spec = multiAgentSpecFromJson(e.getContent());
			}
			catch (RuntimeException ex) {
				log.warn("Stored multi-agent-spec {} could not be parsed for the listing", e.getName(), ex);
				continue;
			}
			List<AgentSpec> agents = spec.agents();
			AgentSpec last = agents.isEmpty() ? null : agents.get(agents.size() - 1);
			specs.add(new StoredSpecInfo(e.getName(), StoredSpecInfo.MULTI_AGENT_SPEC,
					(last != null) ? goalNameOf(last.goal()) : null, spec.totalSteps(), agents.size(),
					skillCountOf(agents), savedAtOf(e.getSavedAt())));
		}
		specs.sort(Comparator.comparing(StoredSpecInfo::savedAt).reversed());
		return specs;
	}

	private static String goalNameOf(GoalStepSpec goal) {
		return (goal != null) ? goal.name() : null;
	}

	/** The distinct skills an agent spec's steps reference, each named once. */
	private static int skillCountOf(AgentSpec spec) {
		return skillCountOf(List.of(spec));
	}

	/** The distinct skills every given agent's steps reference, each named once. */
	private static int skillCountOf(List<AgentSpec> agents) {
		return (int) agents.stream()
			.flatMap((agent) -> agent.steps().stream())
			.flatMap((step) -> step.references().stream())
			.map(ReferenceSpec::name)
			.distinct()
			.count();
	}

	private static String savedAtOf(Instant savedAt) {
		return (savedAt != null) ? savedAt.toString() : "";
	}

	/**
	 * Records a discovery in the database.
	 * @param sourceType the discovery source type.
	 * @param location the discovery location.
	 * @param docCount the number of discovered documents.
	 */
	public void recordDiscovery(String sourceType, String location, int docCount) {
		StorageBinding b = this.storage.requireMain();
		b.tx().executeWithoutResult((status) -> {
			DiscoveryEntity e = new DiscoveryEntity();
			e.setTs(Instant.now());
			e.setSourceType(sourceType);
			e.setLocation(location);
			e.setDocCount(docCount);
			b.discoveries().save(e);
		});
	}

	/**
	 * The recorded discoveries, most recent first.
	 * @return the recorded discoveries.
	 */
	public List<DiscoveryRecord> discoveries() {
		StorageBinding b = this.storage.main();
		if (b == null) {
			return List.of();
		}
		List<DiscoveryEntity> entities = b.tx().execute((status) -> b.discoveries().findAll());
		return entities.stream()
			.sorted(Comparator.comparing(DiscoveryEntity::getId).reversed())
			.map((e) -> new DiscoveryRecord((e.getTs() == null) ? "" : e.getTs().toString(), e.getSourceType(),
					e.getLocation(), e.getDocCount()))
			.toList();
	}

	private static String requireName(AgentSpec spec) {
		String name = spec.name();
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("The spec has no name to save");
		}
		return sanitize(name);
	}

	/**
	 * A spec name must be a single safe key.
	 * @param name the raw spec name.
	 * @return the sanitized spec name.
	 */
	private static String sanitize(String name) {
		return name.replaceAll("[^A-Za-z0-9._-]", "_");
	}

	/**
	 * The version a spec is stored at: the one its artifact declares, or the default when
	 * it declares none.
	 * @param spec the spec being stored.
	 * @return the version to key the row on.
	 */
	private static String storedVersion(AgentSpec spec) {
		String version = spec.version();
		return (version == null || version.isBlank()) ? AgentSpecEntity.DEFAULT_VERSION : version;
	}

	private static String requireMultiAgentSpecName(MultiAgentSpec spec) {
		String name = spec.process();
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("The multi-agent-spec has no name to save");
		}
		return sanitize(name);
	}

	/**
	 * The version a multi-agent specification is stored at: the one its manifest
	 * declares, or the default when it declares none.
	 * @param spec the multi-agent-spec being stored.
	 * @return the version to key the row on.
	 */
	private static String storedMultiAgentSpecVersion(MultiAgentSpec spec) {
		String version = spec.version();
		return (version == null || version.isBlank()) ? AgentSpecEntity.DEFAULT_VERSION : version;
	}

	/**
	 * Narrows stored rows to one per name, keeping the highest version of each. Every
	 * name-keyed reader goes through here so the rule is not reinvented per reader.
	 * @param <T> the stored row type.
	 * @param rows the rows to narrow.
	 * @param nameOf the row's name.
	 * @param versionOf the row's version.
	 * @return the highest-version row of each name, in first-seen order.
	 */
	private static <T> List<T> highestPerName(List<T> rows, Function<T, String> nameOf, Function<T, String> versionOf) {
		Map<String, T> highest = new LinkedHashMap<>();
		for (T row : rows) {
			highest.merge(nameOf.apply(row), row,
					(kept, candidate) -> (compareVersions(versionOf.apply(kept), versionOf.apply(candidate)) >= 0)
							? kept : candidate);
		}
		return new ArrayList<>(highest.values());
	}

	/**
	 * Compares two stored versions segment by segment, numerically where a segment parses
	 * as an integer. This is the one place the "a name means its highest version" rule
	 * lives, and it has to be Java rather than an {@code ORDER BY version DESC}:
	 * lexicographic order puts {@code 1.9} above {@code 1.10}.
	 * @param one the version to place.
	 * @param other the version to place it against.
	 * @return a negative, zero or positive value as {@code one} is lower, equal or higher
	 * than {@code other}.
	 */
	private static int compareVersions(String one, String other) {
		String[] left = versionSegments(one);
		String[] right = versionSegments(other);
		int segments = Math.max(left.length, right.length);
		for (int index = 0; index < segments; index++) {
			String leftSegment = (index < left.length) ? left[index] : null;
			String rightSegment = (index < right.length) ? right[index] : null;
			int comparison = compareVersionSegments(leftSegment, rightSegment);
			if (comparison != 0) {
				return comparison;
			}
		}
		return 0;
	}

	private static String[] versionSegments(String version) {
		return (version == null || version.isBlank()) ? new String[0] : version.trim().split("\\.");
	}

	private static int compareVersionSegments(String one, String other) {
		if (one == null) {
			return (other != null) ? -1 : 0;
		}
		if (other == null) {
			return 1;
		}
		Long oneNumber = asNumber(one);
		Long otherNumber = asNumber(other);
		if ((oneNumber != null) && (otherNumber != null)) {
			return oneNumber.compareTo(otherNumber);
		}
		return one.compareTo(other);
	}

	private static Long asNumber(String segment) {
		try {
			return Long.valueOf(segment);
		}
		catch (NumberFormatException ex) {
			return null;
		}
	}

	private String toJson(AgentSpec spec) {
		try {
			return this.json.writeValueAsString(spec);
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to serialize spec: " + ex.getMessage(), ex);
		}
	}

	private AgentSpec fromJson(String content) {
		try {
			return this.json.readValue(content, AgentSpec.class);
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to deserialize stored spec: " + ex.getMessage(), ex);
		}
	}

	private String toJson(MultiAgentSpec spec) {
		try {
			return this.json.writeValueAsString(spec);
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to serialize multi-agent-spec: " + ex.getMessage(), ex);
		}
	}

	private MultiAgentSpec multiAgentSpecFromJson(String content) {
		try {
			return this.json.readValue(content, MultiAgentSpec.class);
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to deserialize stored multi-agent-spec: " + ex.getMessage(), ex);
		}
	}

	/**
	 * A saved spec's listing metadata.
	 *
	 * @param name the spec name.
	 * @param goal the spec goal name.
	 * @param steps the number of steps.
	 * @param savedAt the save timestamp as a string.
	 */
	public record AgentSpecRecord(String name, String goal, int steps, String savedAt) {
	}

	/**
	 * A saved multi-agent-spec's listing metadata.
	 *
	 * @param name the multi-agent-spec name.
	 * @param agentCount the number of member agents.
	 * @param savedAt the save timestamp as a string.
	 */
	public record MultiAgentSpecRecord(String name, int agentCount, String savedAt) {
	}

	/**
	 * A recorded discovery.
	 *
	 * @param timestamp the discovery timestamp as a string.
	 * @param sourceType the discovery source type.
	 * @param location the discovery location.
	 * @param docCount the number of discovered documents.
	 */
	public record DiscoveryRecord(String timestamp, String sourceType, String location, int docCount) {
	}

}
