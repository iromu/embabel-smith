/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage;

import java.util.List;

import org.iromu.embabel.smith.studio.storage.entity.AgentsPackEntity;
import org.iromu.embabel.smith.studio.storage.entity.DiscoveryEntity;
import org.iromu.embabel.smith.studio.storage.entity.PackEntity;
import org.iromu.embabel.smith.studio.storage.entity.PackFileEntity;
import org.iromu.embabel.smith.studio.storage.entity.TraceEntity;

/**
 * Copies every stored row from one binding to another — the migration behind the storage
 * pane's migrate action, which serves both the H2-fallback hand-over and an
 * external-to-external copy. The natural-key tables are merged as stored (a row the
 * target already holds at the same key is replaced), while the identity-keyed tables are
 * copied as fresh rows so the target's own sequences stay authoritative.
 *
 * @author Ivan Rodriguez
 */
public final class StorageMigration {

	private StorageMigration() {
	}

	/**
	 * Copies every row of the source binding into the target binding.
	 * @param source the binding to read from.
	 * @param target the binding to write to.
	 * @return how many rows each table contributed.
	 */
	public static MigrationCounts copy(StorageBinding source, StorageBinding target) {
		List<PackEntity> packs = source.tx().execute((status) -> source.packs().findAll());
		List<PackFileEntity> packFiles = source.tx().execute((status) -> source.packFiles().findAll());
		List<AgentsPackEntity> agentsPacks = source.tx().execute((status) -> source.agentsPacks().findAll());
		List<DiscoveryEntity> discoveries = source.tx().execute((status) -> source.discoveries().findAll());
		List<TraceEntity> traces = source.tx().execute((status) -> source.traces().findAll());
		target.tx().executeWithoutResult((status) -> {
			target.packs().saveAll(packs);
			target.packFiles().saveAll(packFiles);
			target.agentsPacks().saveAll(agentsPacks);
			target.discoveries().saveAll(discoveries.stream().map(StorageMigration::copy).toList());
			target.traces().saveAll(traces.stream().map(StorageMigration::copy).toList());
		});
		return new MigrationCounts(packs.size(), packFiles.size(), agentsPacks.size(), discoveries.size(),
				traces.size());
	}

	private static DiscoveryEntity copy(DiscoveryEntity row) {
		DiscoveryEntity e = new DiscoveryEntity();
		e.setTs(row.getTs());
		e.setSourceType(row.getSourceType());
		e.setLocation(row.getLocation());
		e.setDocCount(row.getDocCount());
		return e;
	}

	private static TraceEntity copy(TraceEntity row) {
		TraceEntity e = new TraceEntity();
		e.setRunId(row.getRunId());
		e.setTs(row.getTs());
		e.setSourceUri(row.getSourceUri());
		e.setSourceRef(row.getSourceRef());
		e.setResolvedAt(row.getResolvedAt());
		e.setPackName(row.getPackName());
		e.setPackContentHash(row.getPackContentHash());
		e.setGoal(row.getGoal());
		e.setInput(row.getInput());
		e.setPlanner(row.getPlanner());
		e.setTrustTier(row.getTrustTier());
		e.setStepsJson(row.getStepsJson());
		e.setSuccess(row.isSuccess());
		e.setError(row.getError());
		e.setOutputExcerpt(row.getOutputExcerpt());
		return e;
	}

	/**
	 * The rows a copy moved, per table.
	 *
	 * @param packs the agent-spec rows.
	 * @param packFiles the stored skill-file rows.
	 * @param agentsPacks the agents-pack rows.
	 * @param discoveries the discovery-history rows.
	 * @param traces the trace rows.
	 */
	public record MigrationCounts(int packs, int packFiles, int agentsPacks, int discoveries, int traces) {
	}

}
