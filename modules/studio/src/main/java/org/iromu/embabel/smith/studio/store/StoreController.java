/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.io.AgentsPackReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentsPack;
import org.iromu.embabel.smith.studio.generate.FlowValidator;
import org.iromu.embabel.smith.studio.skill.SaveSkillFileRequest;
import org.iromu.embabel.smith.studio.skill.SaveSkillFileResponse;
import org.iromu.embabel.smith.studio.skill.SkillFileDto;
import org.iromu.embabel.smith.studio.skill.SkillFilesResponse;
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

	/**
	 * The saved specs — agent specs and agents-packs in one list — each carrying the goal
	 * name, step count, agent count and skill count the selectors show.
	 * @return the listing entries.
	 */
	@GetMapping("/api/store/specs")
	public List<StoredSpecInfo> listSpecs() {
		return this.store.listSpecs();
	}

	@GetMapping("/api/store/packs/{name}")
	public StoredPackResponse loadPack(@PathVariable("name") String name) {
		AgentSpec pack;
		try {
			pack = this.store.loadPack(name);
		}
		catch (RuntimeException ex) {
			return StoredPackResponse.failed(messageOf(ex));
		}
		if (pack == null) {
			return StoredPackResponse.failed("No saved pack named '" + name + "'.");
		}
		return StoredPackResponse.of(pack, PackValidation.issuesOf(pack));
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
		List<String> issues = PackValidation.issuesOf(pack);
		if (!issues.isEmpty()) {
			return ImportPackResponse.failed("The agent spec is not valid: " + String.join("; ", issues));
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
		List<String> issues = PackValidation.issuesOf(pack);
		if (!issues.isEmpty()) {
			return ImportPackResponse.failed("The agents-pack is not valid: " + String.join("; ", issues));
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

	// Best-effort on purpose: a capture failure must not fail an import the pack already
	// earned.
	private void captureSkillFiles(Path dir, String name) {
		try {
			this.store.savePackFiles(name, PackSkillFiles.capture(dir));
		}
		catch (IOException | RuntimeException ex) {
			log.warn("Skill files for pack {} could not be captured", name, ex);
		}
	}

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
		int status = (ex instanceof org.iromu.embabel.smith.studio.storage.StorageNotConfiguredException) ? 503 : 500;
		return ResponseEntity.status(status).body(null);
	}

	private byte[] zipPack(AgentSpec pack) throws IOException {
		Path tmp = Files.createTempDirectory("embabel-smith-export-");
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
