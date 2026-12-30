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
import org.iromu.embabel.smith.specformat.io.MultiAgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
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

	private final MultiAgentSpecReader multiAgentSpecReader = new MultiAgentSpecReader();

	public StoreController(ProcessStore store) {
		this.store = store;
	}

	@GetMapping("/api/store/agent-specs")
	public List<StoredAgentSpecInfo> listAgentSpecs() {
		return this.store.listAgentSpecs()
			.stream()
			.map((p) -> new StoredAgentSpecInfo(p.name(), p.goal(), p.steps(), p.savedAt()))
			.toList();
	}

	/**
	 * The saved specs — agent specs and multi-agent-specs in one list — each carrying the
	 * goal name, step count, agent count and skill count the selectors show.
	 * @return the listing entries.
	 */
	@GetMapping("/api/store/specs")
	public List<StoredSpecInfo> listSpecs() {
		return this.store.listSpecs();
	}

	@GetMapping("/api/store/agent-specs/{name}")
	public StoredAgentSpecResponse loadAgentSpec(@PathVariable("name") String name) {
		AgentSpec spec;
		try {
			spec = this.store.loadAgentSpec(name);
		}
		catch (RuntimeException ex) {
			return StoredAgentSpecResponse.failed(messageOf(ex));
		}
		if (spec == null) {
			return StoredAgentSpecResponse.failed("No saved spec named '" + name + "'.");
		}
		return StoredAgentSpecResponse.of(spec, SpecValidation.issuesOf(spec));
	}

	@PostMapping("/api/store/agent-specs")
	public SaveAgentSpecResponse saveAgentSpec(@RequestBody SaveAgentSpecRequest request) {
		AgentSpec spec = request.spec();
		if (spec == null || spec.name() == null || spec.name().isBlank()) {
			return SaveAgentSpecResponse.failed("No spec to save.");
		}
		String goalProblem = FlowValidator.goalOutputIssue(spec);
		if (goalProblem != null) {
			return SaveAgentSpecResponse.failed(goalProblem);
		}
		try {
			return SaveAgentSpecResponse.of(this.store.saveAgentSpec(spec).name());
		}
		catch (RuntimeException ex) {
			return SaveAgentSpecResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
	}

	@GetMapping("/api/store/agent-specs/{name}/download")
	public ResponseEntity<byte[]> downloadAgentSpec(@PathVariable("name") String name) {
		AgentSpec spec;
		try {
			spec = this.store.loadAgentSpec(name);
		}
		catch (RuntimeException ex) {
			return errorResponse(ex);
		}
		if (spec == null) {
			return ResponseEntity.notFound().build();
		}
		try {
			byte[] zip = zipSpec(spec);
			ContentDisposition disposition = ContentDisposition.attachment().filename(name + ".zip").build();
			return ResponseEntity.ok()
				.header("Content-Disposition", disposition.toString())
				.contentType(MediaType.APPLICATION_OCTET_STREAM)
				.body(zip);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Failed to export spec '" + name + "': " + ex.getMessage(), ex);
		}
	}

	@PostMapping("/api/store/agent-specs/import")
	public ImportAgentSpecResponse importSpec(@RequestBody ImportAgentSpecRequest request) {
		String path = request.path();
		if (path == null || path.isBlank()) {
			return ImportAgentSpecResponse.failed("No path given.");
		}
		Path dir = Path.of(expandHome(path.trim()));
		if (Files.isRegularFile(dir.resolve("agents.yml"))) {
			return importMultiAgentSpec(dir);
		}
		if (!Files.isRegularFile(dir.resolve("manifest.yml"))) {
			return ImportAgentSpecResponse.failed("Not a valid agent-spec directory (no manifest.yml): " + path);
		}
		AgentSpec spec;
		try {
			spec = this.reader.read(dir);
		}
		catch (IOException ex) {
			return ImportAgentSpecResponse.failed("Failed to read agent-spec directory: " + ex.getMessage());
		}
		if (spec.name() == null || spec.name().isBlank()) {
			return ImportAgentSpecResponse.failed("The agent-spec directory has no spec name.");
		}
		String goalProblem = FlowValidator.goalOutputIssue(spec);
		if (goalProblem != null) {
			return ImportAgentSpecResponse.failed(goalProblem);
		}
		List<String> issues = SpecValidation.issuesOf(spec);
		if (!issues.isEmpty()) {
			return ImportAgentSpecResponse.failed("The agent spec is not valid: " + String.join("; ", issues));
		}
		String name;
		try {
			name = this.store.saveAgentSpec(spec).name();
		}
		catch (RuntimeException ex) {
			return ImportAgentSpecResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
		captureSkillFiles(dir, name);
		return ImportAgentSpecResponse.of(name);
	}

	private ImportAgentSpecResponse importMultiAgentSpec(Path dir) {
		MultiAgentSpec spec;
		try {
			spec = this.multiAgentSpecReader.read(dir);
		}
		catch (IOException ex) {
			return ImportAgentSpecResponse.failed("Failed to read multi-agent-spec directory: " + ex.getMessage());
		}
		if (spec.process() == null || spec.process().isBlank()) {
			return ImportAgentSpecResponse.failed("The multi-agent-spec directory has no name (agents.yml).");
		}
		List<String> issues = SpecValidation.issuesOf(spec);
		if (!issues.isEmpty()) {
			return ImportAgentSpecResponse.failed("The multi-agent-spec is not valid: " + String.join("; ", issues));
		}
		String name;
		try {
			name = this.store.saveMultiAgentSpec(spec).name();
		}
		catch (RuntimeException ex) {
			return ImportAgentSpecResponse.failed(messageOf(ex));
		}
		return ImportAgentSpecResponse.of(name);
	}

	// Best-effort on purpose: a capture failure must not fail an import the spec already
	// earned.
	private void captureSkillFiles(Path dir, String name) {
		try {
			this.store.saveAgentSpecFiles(name, AgentSpecSkillFiles.capture(dir));
		}
		catch (IOException | RuntimeException ex) {
			log.warn("Skill files for spec {} could not be captured", name, ex);
		}
	}

	@GetMapping("/api/store/agent-specs/{name}/skill-files")
	public SkillFilesResponse skillFiles(@PathVariable("name") String name) {
		AgentSpec spec;
		try {
			spec = this.store.loadAgentSpec(name);
		}
		catch (RuntimeException ex) {
			return SkillFilesResponse.failed(messageOf(ex));
		}
		if (spec == null) {
			return SkillFilesResponse.failed("No saved spec named '" + name + "'.");
		}
		try {
			List<SkillFileDto> files = this.store.loadAgentSpecFiles(name)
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

	@PutMapping("/api/store/agent-specs/{name}/skill-files")
	public SaveSkillFileResponse saveSkillFile(@PathVariable("name") String name,
			@RequestBody SaveSkillFileRequest request) {
		String path = safeSkillPath(request.path());
		if (path == null) {
			return SaveSkillFileResponse.failed(
					"Refusing to save '" + request.path() + "': a skill file must be a relative path under skills/.");
		}
		try {
			this.store.saveAgentSpecFile(name, path, request.content());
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

	private byte[] zipSpec(AgentSpec spec) throws IOException {
		Path tmp = Files.createTempDirectory("embabel-smith-export-");
		try {
			this.writer.write(spec, tmp);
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
