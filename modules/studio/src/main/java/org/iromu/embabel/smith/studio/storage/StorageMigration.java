/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage;

import java.util.List;

import org.iromu.embabel.smith.studio.storage.entity.AgentSpecEntity;
import org.iromu.embabel.smith.studio.storage.entity.AgentSpecFileEntity;
import org.iromu.embabel.smith.studio.storage.entity.DiscoveryEntity;
import org.iromu.embabel.smith.studio.storage.entity.MultiAgentSpecEntity;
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
	 * Copies every row of the source binding into the target binding. Reads all tables in
	 * a single transaction so the snapshot is consistent — rows committed between
	 * individual reads cannot be lost.
	 * @param source the binding to read from.
	 * @param target the binding to write to.
	 * @return how many rows each table contributed.
	 */
	public static MigrationCounts copy(StorageBinding source, StorageBinding target) {
		// One transaction for all reads gives a consistent snapshot of the source.
		Snapshot snap = source.tx()
			.execute((status) -> new Snapshot(source.specs().findAll(), source.specFiles().findAll(),
					source.multiAgentSpecs().findAll(), source.discoveries().findAll(), source.traces().findAll()));
		target.tx().executeWithoutResult((status) -> {
			target.specs().saveAll(snap.specs());
			target.specFiles().saveAll(snap.specFiles());
			target.multiAgentSpecs().saveAll(snap.multiAgentSpecs());
			target.discoveries().saveAll(snap.discoveries().stream().map(StorageMigration::copy).toList());
			target.traces().saveAll(snap.traces().stream().map(StorageMigration::copy).toList());
		});
		return new MigrationCounts(snap.specs().size(), snap.specFiles().size(), snap.multiAgentSpecs().size(),
				snap.discoveries().size(), snap.traces().size());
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
		e.setSpecName(row.getSpecName());
		e.setSpecContentHash(row.getSpecContentHash());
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

	private record Snapshot(List<AgentSpecEntity> specs, List<AgentSpecFileEntity> specFiles,
			List<MultiAgentSpecEntity> multiAgentSpecs, List<DiscoveryEntity> discoveries, List<TraceEntity> traces) {
	}

	/**
	 * The rows a copy moved, per table.
	 *
	 * @param specs the agent-spec rows.
	 * @param specFiles the stored skill-file rows.
	 * @param multiAgentSpecs the multi-agent-spec rows.
	 * @param discoveries the discovery-history rows.
	 * @param traces the trace rows.
	 */
	public record MigrationCounts(int specs, int specFiles, int multiAgentSpecs, int discoveries, int traces) {
	}

}
