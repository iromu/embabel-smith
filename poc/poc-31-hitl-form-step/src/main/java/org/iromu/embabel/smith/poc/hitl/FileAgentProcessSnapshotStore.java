/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.hitl;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.core.persistence.AgentProcessPersistenceException;
import com.embabel.agent.spi.persistence.AgentProcessSnapshotStore;
import com.embabel.agent.spi.persistence.SerializedAgentProcessSnapshot;
import com.embabel.agent.spi.persistence.StoredSnapshotMetadata;
import tools.jackson.databind.ObjectMapper;

import org.springframework.http.MediaType;

/**
 * A file-backed AgentProcessSnapshotStore: one directory per process, one JSON envelope
 * per version. The envelope carries the lookup and concurrency metadata beside the opaque
 * payload, base64'd — the store never inspects the payload, exactly as the interface
 * requires. This is the "persistent store" half of the checkpoint claim: a run that parks
 * writes here, and a runtime that lost its memory reads it back.
 *
 * @author Ivan Rodriguez
 */
public class FileAgentProcessSnapshotStore implements AgentProcessSnapshotStore {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private final Path directory;

	public FileAgentProcessSnapshotStore(Path directory) {
		this.directory = directory;
	}

	public Path getDirectory() {
		return this.directory;
	}

	@Override
	public StoredSnapshotMetadata save(SerializedAgentProcessSnapshot snapshot, Long expectedVersion) {
		SerializedAgentProcessSnapshot existing = findLatestByProcessId(snapshot.getProcessId());
		if (expectedVersion == null) {
			if (existing != null) {
				throw new AgentProcessPersistenceException("Snapshot for process " + snapshot.getProcessId()
						+ " already exists at version " + existing.getVersion(), null);
			}
		}
		else if ((existing != null) && existing.getVersion() != expectedVersion) {
			throw new AgentProcessPersistenceException("Version mismatch for process " + snapshot.getProcessId()
					+ ": expected " + expectedVersion + ", stored " + existing.getVersion(), null);
		}
		Path processDirectory = this.directory.resolve(snapshot.getProcessId());
		try {
			Files.createDirectories(processDirectory);
			Envelope envelope = new Envelope(snapshot.getProcessId(), snapshot.getParentId(), snapshot.getAgentName(),
					snapshot.getStatus().name(), snapshot.getVersion(), snapshot.getContentType().toString(),
					Base64.getEncoder().encodeToString(snapshot.getPayload()), snapshot.getCreatedAt().toString(),
					snapshot.getUpdatedAt().toString());
			Files.writeString(processDirectory.resolve("v" + snapshot.getVersion() + ".json"),
					MAPPER.writeValueAsString(envelope));
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not write snapshot for process " + snapshot.getProcessId(), ex);
		}
		return new StoredSnapshotMetadata(snapshot.getProcessId(), snapshot.getVersion(), snapshot.getUpdatedAt());
	}

	@Override
	public SerializedAgentProcessSnapshot findLatestByProcessId(String processId) {
		Path processDirectory = this.directory.resolve(processId);
		if (!Files.isDirectory(processDirectory)) {
			return null;
		}
		try (Stream<Path> versions = Files.list(processDirectory)) {
			return versions.filter((path) -> path.getFileName().toString().startsWith("v"))
				.max(Comparator.comparingLong(FileAgentProcessSnapshotStore::versionOf))
				.map(FileAgentProcessSnapshotStore::read)
				.orElse(null);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not list snapshots for process " + processId, ex);
		}
	}

	@Override
	public List<SerializedAgentProcessSnapshot> findByParentId(String parentId) {
		try (Stream<Path> processes = Files.list(this.directory)) {
			return processes.filter(Files::isDirectory)
				.map((processDirectory) -> findLatestByProcessId(processDirectory.getFileName().toString()))
				.filter(Objects::nonNull)
				.filter((snapshot) -> parentId.equals(snapshot.getParentId()))
				.toList();
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not list processes in " + this.directory, ex);
		}
	}

	@Override
	public void delete(String processId) {
		Path processDirectory = this.directory.resolve(processId);
		if (!Files.isDirectory(processDirectory)) {
			return;
		}
		try (Stream<Path> walk = Files.walk(processDirectory)) {
			walk.sorted(Comparator.reverseOrder()).forEach((path) -> {
				try {
					Files.delete(path);
				}
				catch (IOException ex) {
					throw new UncheckedIOException(ex);
				}
			});
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not delete snapshots for process " + processId, ex);
		}
	}

	private static long versionOf(Path path) {
		String name = path.getFileName().toString();
		return Long.parseLong(name.substring(1, name.length() - ".json".length()));
	}

	private static SerializedAgentProcessSnapshot read(Path path) {
		try {
			Envelope envelope = MAPPER.readValue(Files.readString(path), Envelope.class);
			return new SerializedAgentProcessSnapshot(envelope.processId(), envelope.parentId(), envelope.agentName(),
					AgentProcessStatusCode.valueOf(envelope.status()), envelope.version(),
					MediaType.parseMediaType(envelope.contentType()), Base64.getDecoder().decode(envelope.payload()),
					Instant.parse(envelope.createdAt()), Instant.parse(envelope.updatedAt()), Map.of());
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Could not read snapshot " + path, ex);
		}
	}

	record Envelope(String processId, String parentId, String agentName, String status, long version,
			String contentType, String payload, String createdAt, String updatedAt) {
	}

}
