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
import org.iromu.embabel.smith.specformat.model.AgentsPack;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.iromu.embabel.smith.studio.storage.StorageBinding;
import org.iromu.embabel.smith.studio.storage.StorageContext;
import org.iromu.embabel.smith.studio.storage.entity.AgentsPackEntity;
import org.iromu.embabel.smith.studio.storage.entity.DiscoveryEntity;
import org.iromu.embabel.smith.studio.storage.entity.PackEntity;
import org.iromu.embabel.smith.studio.storage.entity.PackFileEntity;
import org.iromu.embabel.smith.studio.storage.entity.PackFileEntityId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * The durable store for generated agent specs and discovery history. A saved pack is one
 * row keyed by {@code (name, version)} whose {@code content} is the {@link AgentSpec}
 * serialized as JSON, so each version of a pack is kept, and a bare name means the pack's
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
	 * Saves the pack at the version its artifact declares, as the row for that
	 * {@code (name, version)}: republishing a version updates it, a new version adds a
	 * row. A pack declaring no version is stored at {@link PackEntity#DEFAULT_VERSION}.
	 * @param pack the agent spec to save.
	 * @return the saved pack's listing record.
	 */
	public PackRecord savePack(AgentSpec pack) {
		String name = requireName(pack);
		StorageBinding b = this.storage.requireMain();
		return b.tx().execute((status) -> {
			PackEntity e = new PackEntity();
			e.setName(name);
			e.setVersion(storedVersion(pack));
			e.setGoal((pack.goal() == null) ? null : pack.goal().name());
			e.setSteps(pack.steps().size());
			e.setSavedAt(Instant.now());
			e.setContent(toJson(pack));
			b.packs().save(e);
			return new PackRecord(name, e.getGoal(), e.getSteps(), e.getSavedAt().toString());
		});
	}

	/**
	 * Saves the pack when a database is bound, and records nothing when none is — the
	 * entry point for a caller that must not fail because storage was never configured.
	 * @param pack the agent spec to save.
	 * @return the saved pack's listing record, or {@code null} when no database is bound.
	 */
	public PackRecord savePackWhenConfigured(AgentSpec pack) {
		if (!this.storage.isBound()) {
			return null;
		}
		return savePack(pack);
	}

	/**
	 * The saved packs, most recently saved first. A name held at several versions is
	 * listed once, by its highest version, so the listing agrees with
	 * {@link #loadPack(String)}.
	 * @return the saved packs.
	 */
	public List<PackRecord> listPacks() {
		StorageBinding b = this.storage.main();
		if (b == null) {
			return List.of();
		}
		List<PackEntity> entities = b.tx().execute((status) -> b.packs().findAll());
		return highestPerName(entities, PackEntity::getName, PackEntity::getVersion).stream()
			.map((e) -> new PackRecord(e.getName(), e.getGoal(), e.getSteps(),
					(e.getSavedAt() == null) ? "" : e.getSavedAt().toString()))
			.sorted(Comparator.comparing(ProcessStore.PackRecord::savedAt).reversed())
			.toList();
	}

	/**
	 * Loads a saved pack by name, resolving the name to its highest version, or
	 * {@code null} when no such pack is stored.
	 * @param name the pack name to load.
	 * @return the stored agent spec, or {@code null} when no such pack is stored.
	 */
	public AgentSpec loadPack(String name) {
		StorageBinding b = this.storage.requireMain();
		// No derived query: the ANTLR parser a finder would need is shadowed on this
		// classpath (see PackRepository), so the rows are fetched and narrowed here.
		List<PackEntity> rows = b.tx()
			.execute((status) -> b.packs().findAll().stream().filter((row) -> name.equals(row.getName())).toList());
		if (rows.isEmpty()) {
			return null;
		}
		return fromJson(highestPerName(rows, PackEntity::getName, PackEntity::getVersion).get(0).getContent());
	}

	/**
	 * Replaces every file stored for a pack with the given set. This is the import path's
	 * write: a pack's {@code skills/} files are whatever the import captured, so a
	 * re-import replaces the previous set rather than merging into it. A pack whose files
	 * are keyed by name keeps them across pack versions, matching
	 * {@link #loadPack(String)}'s bare-name rule.
	 * @param packName the pack the files belong to.
	 * @param files the files to store, each keyed by its path within the pack.
	 */
	public void savePackFiles(String packName, Map<String, String> files) {
		String name = sanitize(packName);
		StorageBinding b = this.storage.requireMain();
		b.tx().executeWithoutResult((status) -> {
			List<PackFileEntity> existing = b.packFiles()
				.findAll()
				.stream()
				.filter((e) -> name.equals(e.getPackName()))
				.toList();
			if (!existing.isEmpty()) {
				b.packFiles().deleteAll(existing);
			}
			for (Map.Entry<String, String> entry : files.entrySet()) {
				b.packFiles().save(fileRow(name, entry.getKey(), entry.getValue()));
			}
		});
	}

	/**
	 * The files stored for a pack, each keyed by its path within the pack, ordered by
	 * path. An empty map means the pack carries no stored skill files — either it was
	 * imported without a {@code skills/} folder or none was captured.
	 * @param packName the pack to read.
	 * @return the pack's files, path-ordered; empty when it has none.
	 */
	public Map<String, String> loadPackFiles(String packName) {
		StorageBinding b = this.storage.requireMain();
		String name = sanitize(packName);
		List<PackFileEntity> rows = b.tx()
			.execute((status) -> b.packFiles().findAll().stream().filter((e) -> name.equals(e.getPackName())).toList());
		Map<String, String> files = new TreeMap<>();
		for (PackFileEntity row : rows) {
			files.put(row.getPath(), row.getContent());
		}
		return files;
	}

	/**
	 * Stores one file for a pack, replacing any file already stored at that path. The
	 * editor path's write: a single file edited in the studio is saved on its own,
	 * leaving the rest of the pack's files untouched.
	 * @param packName the pack the file belongs to.
	 * @param path the file's path within the pack, e.g. {@code skills/repo-map/SKILL.md}.
	 * @param content the file's new text.
	 */
	public void savePackFile(String packName, String path, String content) {
		String name = sanitize(packName);
		StorageBinding b = this.storage.requireMain();
		b.tx().executeWithoutResult((status) -> {
			PackFileEntity row = b.packFiles()
				.findById(new PackFileEntityId(name, path))
				.orElseGet(PackFileEntity::new);
			row.setPackName(name);
			row.setPath(path);
			row.setContent(content);
			row.setUpdatedAt(Instant.now());
			b.packFiles().save(row);
		});
	}

	private static PackFileEntity fileRow(String packName, String path, String content) {
		PackFileEntity e = new PackFileEntity();
		e.setPackName(packName);
		e.setPath(path);
		e.setContent(content);
		e.setUpdatedAt(Instant.now());
		return e;
	}

	/**
	 * Saves the agents-pack at the version its manifest declares, as the row for that
	 * {@code (name, version)}: republishing a version updates it, a new version adds a
	 * row. An agents-pack declaring no version is stored at
	 * {@link PackEntity#DEFAULT_VERSION}. Its name is the manifest's {@code process} key,
	 * sanitized exactly like a pack name.
	 * @param pack the agents-pack to save.
	 * @return the saved agents-pack's listing record.
	 */
	public AgentsPackRecord saveAgentsPack(AgentsPack pack) {
		String name = requireAgentsPackName(pack);
		StorageBinding b = this.storage.requireMain();
		return b.tx().execute((status) -> {
			AgentsPackEntity e = new AgentsPackEntity();
			e.setName(name);
			e.setVersion(storedAgentsPackVersion(pack));
			e.setAgentCount(pack.agents().size());
			e.setSavedAt(Instant.now());
			e.setContent(toJson(pack));
			b.agentsPacks().save(e);
			return new AgentsPackRecord(name, e.getAgentCount(), e.getSavedAt().toString());
		});
	}

	/**
	 * Loads a saved agents-pack by name, resolving the name to its highest version, or
	 * {@code null} when no such agents-pack is stored.
	 * @param name the agents-pack name to load.
	 * @return the stored agents-pack, or {@code null} when no such agents-pack is stored.
	 */
	public AgentsPack loadAgentsPack(String name) {
		StorageBinding b = this.storage.requireMain();
		// No derived query: the ANTLR parser a finder would need is shadowed on this
		// classpath (see AgentsPackRepository), so the rows are fetched and narrowed
		// here.
		List<AgentsPackEntity> rows = b.tx()
			.execute((
					status) -> b.agentsPacks().findAll().stream().filter((row) -> name.equals(row.getName())).toList());
		if (rows.isEmpty()) {
			return null;
		}
		return agentsPackFromJson(
				highestPerName(rows, AgentsPackEntity::getName, AgentsPackEntity::getVersion).get(0).getContent());
	}

	/**
	 * The saved agents-packs, most recently saved first. A name held at several versions
	 * is listed once, by its highest version, so the listing agrees with
	 * {@link #loadAgentsPack(String)}.
	 * @return the saved agents-packs.
	 */
	public List<AgentsPackRecord> listAgentsPacks() {
		StorageBinding b = this.storage.main();
		if (b == null) {
			return List.of();
		}
		List<AgentsPackEntity> entities = b.tx().execute((status) -> b.agentsPacks().findAll());
		return highestPerName(entities, AgentsPackEntity::getName, AgentsPackEntity::getVersion).stream()
			.map((e) -> new AgentsPackRecord(e.getName(), e.getAgentCount(),
					(e.getSavedAt() == null) ? "" : e.getSavedAt().toString()))
			.sorted(Comparator.comparing(AgentsPackRecord::savedAt).reversed())
			.toList();
	}

	/**
	 * The saved specs — agent specs and agents-packs alike — in one listing, each entry
	 * carrying the goal name, step count, agent count and skill count a selector shows.
	 * The counts are derived from the stored content, and a name held at several versions
	 * is listed once, by its highest version, so the listing agrees with
	 * {@link #loadPack(String)} and {@link #loadAgentsPack(String)}. A row whose content
	 * no longer parses is left out rather than failing the whole listing.
	 * @return the saved specs, most recently saved first.
	 */
	public List<StoredSpecInfo> listSpecs() {
		StorageBinding b = this.storage.main();
		if (b == null) {
			return List.of();
		}
		List<StoredSpecInfo> specs = new ArrayList<>();
		List<PackEntity> packRows = b.tx().execute((status) -> b.packs().findAll());
		for (PackEntity e : highestPerName(packRows, PackEntity::getName, PackEntity::getVersion)) {
			AgentSpec spec;
			try {
				spec = fromJson(e.getContent());
			}
			catch (RuntimeException ex) {
				log.warn("Stored pack {} could not be parsed for the listing", e.getName(), ex);
				continue;
			}
			specs.add(new StoredSpecInfo(e.getName(), StoredSpecInfo.SPEC, goalNameOf(spec.goal()), spec.steps().size(),
					1, skillCountOf(spec), savedAtOf(e.getSavedAt())));
		}
		List<AgentsPackEntity> agentsRows = b.tx().execute((status) -> b.agentsPacks().findAll());
		for (AgentsPackEntity e : highestPerName(agentsRows, AgentsPackEntity::getName, AgentsPackEntity::getVersion)) {
			AgentsPack pack;
			try {
				pack = agentsPackFromJson(e.getContent());
			}
			catch (RuntimeException ex) {
				log.warn("Stored agents-pack {} could not be parsed for the listing", e.getName(), ex);
				continue;
			}
			List<AgentSpec> agents = pack.agents();
			AgentSpec last = agents.isEmpty() ? null : agents.get(agents.size() - 1);
			specs.add(new StoredSpecInfo(e.getName(), StoredSpecInfo.AGENTS_PACK,
					(last != null) ? goalNameOf(last.goal()) : null, pack.totalSteps(), agents.size(),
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

	private static String requireName(AgentSpec pack) {
		String name = pack.name();
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("The pack has no name to save");
		}
		return sanitize(name);
	}

	/**
	 * A pack name must be a single safe key.
	 * @param name the raw pack name.
	 * @return the sanitized pack name.
	 */
	private static String sanitize(String name) {
		return name.replaceAll("[^A-Za-z0-9._-]", "_");
	}

	/**
	 * The version a pack is stored at: the one its artifact declares, or the default when
	 * it declares none.
	 * @param pack the pack being stored.
	 * @return the version to key the row on.
	 */
	private static String storedVersion(AgentSpec pack) {
		String version = pack.version();
		return (version == null || version.isBlank()) ? PackEntity.DEFAULT_VERSION : version;
	}

	private static String requireAgentsPackName(AgentsPack pack) {
		String name = pack.process();
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("The agents-pack has no name to save");
		}
		return sanitize(name);
	}

	/**
	 * The version an agents-pack is stored at: the one its manifest declares, or the
	 * default when it declares none.
	 * @param pack the agents-pack being stored.
	 * @return the version to key the row on.
	 */
	private static String storedAgentsPackVersion(AgentsPack pack) {
		String version = pack.version();
		return (version == null || version.isBlank()) ? PackEntity.DEFAULT_VERSION : version;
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

	private String toJson(AgentSpec pack) {
		try {
			return this.json.writeValueAsString(pack);
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to serialize pack: " + ex.getMessage(), ex);
		}
	}

	private AgentSpec fromJson(String content) {
		try {
			return this.json.readValue(content, AgentSpec.class);
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to deserialize stored pack: " + ex.getMessage(), ex);
		}
	}

	private String toJson(AgentsPack pack) {
		try {
			return this.json.writeValueAsString(pack);
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to serialize agents-pack: " + ex.getMessage(), ex);
		}
	}

	private AgentsPack agentsPackFromJson(String content) {
		try {
			return this.json.readValue(content, AgentsPack.class);
		}
		catch (Exception ex) {
			throw new IllegalStateException("Failed to deserialize stored agents-pack: " + ex.getMessage(), ex);
		}
	}

	/**
	 * A saved pack's listing metadata.
	 *
	 * @param name the pack name.
	 * @param goal the pack goal name.
	 * @param steps the number of steps.
	 * @param savedAt the save timestamp as a string.
	 */
	public record PackRecord(String name, String goal, int steps, String savedAt) {
	}

	/**
	 * A saved agents-pack's listing metadata.
	 *
	 * @param name the agents-pack name.
	 * @param agentCount the number of member agents.
	 * @param savedAt the save timestamp as a string.
	 */
	public record AgentsPackRecord(String name, int agentCount, String savedAt) {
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
