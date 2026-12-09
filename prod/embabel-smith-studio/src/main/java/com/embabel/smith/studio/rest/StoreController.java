/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.rest;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.embabel.smith.common.io.AgentSpecReader;
import com.embabel.smith.common.io.AgentSpecWriter;
import com.embabel.smith.common.io.AgentsPackReader;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.model.AgentsPack;
import com.embabel.smith.studio.generate.FlowValidator;
import com.embabel.smith.studio.rest.dto.DiscoveryRecordDto;
import com.embabel.smith.studio.rest.dto.ImportPackRequest;
import com.embabel.smith.studio.rest.dto.ImportPackResponse;
import com.embabel.smith.studio.rest.dto.SavePackRequest;
import com.embabel.smith.studio.rest.dto.SavePackResponse;
import com.embabel.smith.studio.rest.dto.SaveSkillFileRequest;
import com.embabel.smith.studio.rest.dto.SaveSkillFileResponse;
import com.embabel.smith.studio.rest.dto.SkillFileDto;
import com.embabel.smith.studio.rest.dto.SkillFilesResponse;
import com.embabel.smith.studio.rest.dto.StoredPackInfo;
import com.embabel.smith.studio.rest.dto.StoredPackResponse;
import com.embabel.smith.studio.store.PackSkillFiles;
import com.embabel.smith.studio.store.ProcessStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The workspace's durable store surface (change: smith-studio-postgres-storage): save,
 * list, and reload generated agent specs, review the discovery history, export a saved
 * pack as a zip, and import an agent-spec directory from the filesystem. Offline — no
 * model call.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class StoreController {

	private static final Logger log = LoggerFactory.getLogger(StoreController.class);

	private final ProcessStore store;

	private final AgentSpecWriter writer = new AgentSpecWriter();

	private final AgentSpecReader reader = new AgentSpecReader();

	private final AgentsPackReader agentsPackReader = new AgentsPackReader();

	public StoreController(ProcessStore store) {
		this.store = store;
	}

	@GetMapping("/api/store/packs")
	public List<StoredPackInfo> listPacks() {
		return this.store.listPacks()
			.stream()
			.map((p) -> new StoredPackInfo(p.name(), p.goal(), p.steps(), p.savedAt()))
			.toList();
	}

	@GetMapping("/api/store/packs/{name}")
	public StoredPackResponse loadPack(@PathVariable("name") String name) {
		AgentSpec pack = this.store.loadPack(name);
		if (pack == null) {
			return StoredPackResponse.failed("No saved pack named '" + name + "'.");
		}
		return StoredPackResponse.of(pack);
	}

	@PostMapping("/api/store/packs")
	public SavePackResponse savePack(@RequestBody SavePackRequest request) {
		AgentSpec pack = request.pack();
		if (pack == null || pack.name() == null || pack.name().isBlank()) {
			return SavePackResponse.failed("No pack to save.");
		}
		String goalProblem = FlowValidator.goalOutputIssue(pack);
		if (goalProblem != null) {
			return SavePackResponse.failed(goalProblem);
		}
		try {
			return SavePackResponse.of(this.store.savePack(pack).name());
		}
		catch (RuntimeException ex) {
			return SavePackResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
	}

	/**
	 * Exports a saved pack as a zip in the standard on-disk agent-spec layout (change:
	 * smith-studio-postgres-storage): the stored content is materialized to a temp
	 * directory with the shared {@link AgentSpecWriter} and zipped on demand. An unknown
	 * pack is a 404 with a clear error.
	 * @param name the saved pack to export.
	 * @return the zip bytes as an octet-stream response.
	 */
	@GetMapping("/api/store/packs/{name}/download")
	public ResponseEntity<byte[]> downloadPack(@PathVariable("name") String name) {
		AgentSpec pack;
		try {
			pack = this.store.loadPack(name);
		}
		catch (RuntimeException ex) {
			return errorResponse(ex);
		}
		if (pack == null) {
			return ResponseEntity.notFound().build();
		}
		try {
			byte[] zip = zipPack(pack);
			ContentDisposition disposition = ContentDisposition.attachment().filename(name + ".zip").build();
			return ResponseEntity.ok()
				.header("Content-Disposition", disposition.toString())
				.contentType(MediaType.APPLICATION_OCTET_STREAM)
				.body(zip);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Failed to export pack '" + name + "': " + ex.getMessage(), ex);
		}
	}

	/**
	 * Imports an agent-spec or agents-pack directory from the local filesystem into the
	 * storage database (change: smith-studio-postgres-storage). A directory holding
	 * {@code process.yml} is read as a single multi-agent pack; one holding
	 * {@code manifest.yml} as a single agent-spec. An invalid path fails with a clear
	 * reason and stores nothing.
	 * @param request the import request carrying the directory path.
	 * @return the import result.
	 */
	@PostMapping("/api/store/packs/import")
	public ImportPackResponse importPack(@RequestBody ImportPackRequest request) {
		String path = request.path();
		if (path == null || path.isBlank()) {
			return ImportPackResponse.failed("No path given.");
		}
		Path dir = Path.of(expandHome(path.trim()));
		if (Files.isRegularFile(dir.resolve("process.yml"))) {
			return importAgentsPack(dir);
		}
		if (!Files.isRegularFile(dir.resolve("manifest.yml"))) {
			return ImportPackResponse.failed("Not a valid agent-spec directory (no manifest.yml): " + path);
		}
		AgentSpec pack;
		try {
			pack = this.reader.read(dir);
		}
		catch (IOException ex) {
			return ImportPackResponse.failed("Failed to read agent-spec directory: " + ex.getMessage());
		}
		if (pack.name() == null || pack.name().isBlank()) {
			return ImportPackResponse.failed("The agent-spec directory has no pack name.");
		}
		String goalProblem = FlowValidator.goalOutputIssue(pack);
		if (goalProblem != null) {
			return ImportPackResponse.failed(goalProblem);
		}
		String name;
		try {
			name = this.store.savePack(pack).name();
		}
		catch (RuntimeException ex) {
			return ImportPackResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
		captureSkillFiles(dir, name);
		return ImportPackResponse.of(name);
	}

	/**
	 * Imports an agents-pack directory — a folder holding {@code process.yml} beside its
	 * member agent-spec directories — into the storage database as a single multi-agent
	 * pack. The shared {@link AgentsPackReader} reads the members in the manifest's run
	 * order.
	 * @param dir the agents-pack directory.
	 * @return the import result.
	 */
	private ImportPackResponse importAgentsPack(Path dir) {
		AgentsPack pack;
		try {
			pack = this.agentsPackReader.read(dir);
		}
		catch (IOException ex) {
			return ImportPackResponse.failed("Failed to read agents-pack directory: " + ex.getMessage());
		}
		if (pack.process() == null || pack.process().isBlank()) {
			return ImportPackResponse.failed("The agents-pack directory has no name (process.yml).");
		}
		String name;
		try {
			name = this.store.saveAgentsPack(pack).name();
		}
		catch (RuntimeException ex) {
			return ImportPackResponse.failed(messageOf(ex));
		}
		return ImportPackResponse.of(name);
	}

	/**
	 * Stores the pack's {@code skills/} files beside it so the SKILL box can edit them.
	 * The import is the source of truth for what a pack carries, so the captured set
	 * replaces any previously stored one — including the empty set, when the directory
	 * has no skill folder. A capture that fails leaves the pack stored and says so in the
	 * log rather than failing the import, which the pack itself has already earned.
	 * @param dir the pack directory the import read.
	 * @param name the stored pack's name.
	 */
	private void captureSkillFiles(Path dir, String name) {
		try {
			this.store.savePackFiles(name, PackSkillFiles.capture(dir));
		}
		catch (IOException | RuntimeException ex) {
			log.warn("Skill files for pack {} could not be captured", name, ex);
		}
	}

	/**
	 * The files a stored pack carries in its {@code skills/} folders, so the SKILL box
	 * can show and edit them. An unknown pack is a structured error; a pack with no
	 * stored skill files answers with an empty list rather than a failure, because
	 * "nothing captured" is a state the editor shows, not one it refuses.
	 * @param name the saved pack to read.
	 * @return the pack's skill files, or the reason they could not be read.
	 */
	@GetMapping("/api/store/packs/{name}/skill-files")
	public SkillFilesResponse skillFiles(@PathVariable("name") String name) {
		AgentSpec pack;
		try {
			pack = this.store.loadPack(name);
		}
		catch (RuntimeException ex) {
			return SkillFilesResponse.failed(messageOf(ex));
		}
		if (pack == null) {
			return SkillFilesResponse.failed("No saved pack named '" + name + "'.");
		}
		try {
			List<SkillFileDto> files = this.store.loadPackFiles(name)
				.entrySet()
				.stream()
				.map((entry) -> new SkillFileDto(entry.getKey(), entry.getValue()))
				.toList();
			return SkillFilesResponse.of(files);
		}
		catch (RuntimeException ex) {
			return SkillFilesResponse.failed(messageOf(ex));
		}
	}

	/**
	 * Stores one edited skill file back to the pack. The path is confined to the pack's
	 * {@code skills/} folder: an absolute path, a traversal, or any path outside
	 * {@code skills/} is refused rather than written, so the editor can only ever edit
	 * the skill's own files.
	 * @param name the saved pack the file belongs to.
	 * @param request the file's path within the pack and its new text.
	 * @return whether the file was stored, or the reason it was refused.
	 */
	@PutMapping("/api/store/packs/{name}/skill-files")
	public SaveSkillFileResponse saveSkillFile(@PathVariable("name") String name,
			@RequestBody SaveSkillFileRequest request) {
		String path = safeSkillPath(request.path());
		if (path == null) {
			return SaveSkillFileResponse.failed(
					"Refusing to save '" + request.path() + "': a skill file must be a relative path under skills/.");
		}
		try {
			this.store.savePackFile(name, path, request.content());
			return SaveSkillFileResponse.of();
		}
		catch (RuntimeException ex) {
			return SaveSkillFileResponse.failed(messageOf(ex));
		}
	}

	/**
	 * The path a save is allowed to write, or {@code null} when it is not allowed. A
	 * skill file lives under the pack's {@code skills/} folder; anything absolute,
	 * anything that climbs out with {@code ..}, and anything outside {@code skills/} is
	 * refused.
	 * @param path the path as the request carries it.
	 * @return the normalized safe path, or {@code null} when it must be refused.
	 */
	private static String safeSkillPath(String path) {
		if ((path == null) || path.isBlank()) {
			return null;
		}
		String normalized = path.replace('\\', '/').trim();
		if (normalized.startsWith("/") || normalized.matches("^[A-Za-z]:.*")) {
			return null;
		}
		String safe = Path.of(normalized).normalize().toString().replace('\\', '/');
		if (safe.startsWith("../") || safe.equals("..")) {
			return null;
		}
		return safe.startsWith("skills/") ? safe : null;
	}

	private static String messageOf(RuntimeException ex) {
		return (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
	}

	@GetMapping("/api/store/discoveries")
	public List<DiscoveryRecordDto> discoveries() {
		return this.store.discoveries()
			.stream()
			.map((d) -> new DiscoveryRecordDto(d.timestamp(), d.sourceType(), d.location(), d.docCount()))
			.toList();
	}

	private ResponseEntity<byte[]> errorResponse(RuntimeException ex) {
		// A "storage not configured" error is surfaced as a 503 with the message; other
		// errors as 500.
		int status = (ex instanceof com.embabel.smith.studio.storage.StorageNotConfiguredException) ? 503 : 500;
		return ResponseEntity.status(status).body(null);
	}

	/**
	 * Materializes the pack to a temp directory and zips its contents.
	 * @param pack the pack to export.
	 * @return the zip bytes in the standard on-disk agent-spec layout.
	 */
	private byte[] zipPack(AgentSpec pack) throws IOException {
		Path tmp = Files.createTempDirectory("smith-export-");
		try {
			this.writer.write(pack, tmp);
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			try (ZipOutputStream zip = new ZipOutputStream(out)) {
				try (var files = Files.walk(tmp)) {
					for (Path file : files.filter(Files::isRegularFile).toList()) {
						String entryName = tmp.relativize(file).toString().replace('\\', '/');
						zip.putNextEntry(new ZipEntry(entryName));
						zip.write(Files.readAllBytes(file));
						zip.closeEntry();
					}
				}
			}
			return out.toByteArray();
		}
		finally {
			deleteTree(tmp);
		}
	}

	private static void deleteTree(Path root) {
		try (var files = Files.walk(root)) {
			files.sorted(Comparator.reverseOrder()).forEach((p) -> {
				try {
					Files.deleteIfExists(p);
				}
				catch (IOException ignored) {
					// Best-effort cleanup of the temp export directory.
				}
			});
		}
		catch (IOException ignored) {
			// Best-effort cleanup.
		}
	}

	private static String expandHome(String p) {
		if (p.equals("~")) {
			return System.getProperty("user.home");
		}
		if (p.startsWith("~/")) {
			return System.getProperty("user.home") + p.substring(1);
		}
		return p;
	}

}
