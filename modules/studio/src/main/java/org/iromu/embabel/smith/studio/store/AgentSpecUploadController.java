/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.io.MultiAgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.studio.generate.FlowValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class AgentSpecUploadController {

	private static final Logger log = LoggerFactory.getLogger(AgentSpecUploadController.class);

	// An agent spec is a handful of YAML files and the largest multi-agent folder here
	// holds about eight
	// specs, so 400 sits an order of magnitude above any real spec folder and far below a
	// hostile upload.
	private static final int MAX_FILES = 400;

	/** How the root of the materialized tree is reported when nothing better is known. */
	private static final String ROOT_DISPLAY = ".";

	private final ProcessStore store;

	private final AgentSpecReader reader = new AgentSpecReader();

	private final MultiAgentSpecReader multiAgentSpecReader = new MultiAgentSpecReader();

	public AgentSpecUploadController(ProcessStore store) {
		this.store = store;
	}

	@PostMapping("/api/store/agent-specs/upload")
	public UploadAgentSpecsResponse uploadAgentSpecs(@RequestParam("files") MultipartFile[] files,
			@RequestParam(name = "prefix", required = false) String prefix) {
		if (files.length == 0) {
			return UploadAgentSpecsResponse.failed("No files received.");
		}
		if (files.length > MAX_FILES) {
			return UploadAgentSpecsResponse
				.failed("Upload rejected: " + files.length + " files exceeds the cap of " + MAX_FILES + ".");
		}
		Path root;
		try {
			root = Files.createTempDirectory("embabel-smith-upload-");
		}
		catch (IOException ex) {
			return UploadAgentSpecsResponse.failed("Could not prepare the upload directory: " + ex.getMessage());
		}
		try {
			List<UploadAgentSpecsResponse.Failed> failed = new ArrayList<>();
			for (MultipartFile file : files) {
				materialize(root, file, prefix, failed);
			}
			List<Path> multiAgentSpecDirs = findMultiAgentSpecDirs(root);
			List<Path> agentDirs = findAgentDirs(root, multiAgentSpecDirs);
			if (multiAgentSpecDirs.isEmpty() && agentDirs.isEmpty()) {
				return UploadAgentSpecsResponse.noAgentsFound(
						"No agent spec found in the upload: no manifest.yml or agents.yml in any folder of it.",
						failed);
			}
			List<UploadAgentSpecsResponse.Imported> imported = new ArrayList<>();
			for (Path dir : multiAgentSpecDirs) {
				importMultiAgentSpec(root, dir, prefix, imported, failed);
			}
			for (Path dir : agentDirs) {
				importAgent(root, dir, prefix, imported, failed);
			}
			return UploadAgentSpecsResponse.of(imported, failed);
		}
		catch (IOException ex) {
			log.warn("Upload tree {} could not be scanned", root, ex);
			return UploadAgentSpecsResponse
				.failed(withoutTempRoot("Failed to process the upload: " + ex.getMessage(), root));
		}
		finally {
			deleteTree(root);
		}
	}

	// The container resolves the multipart body before the request is mapped, so a
	// parsing refusal never reaches this handler; it answers the multipart exceptions
	// raised inside the handler call itself.
	@ExceptionHandler(MultipartException.class)
	public UploadAgentSpecsResponse uploadRejected(MultipartException ex) {
		String reason = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
		return UploadAgentSpecsResponse.failed("Upload rejected: " + reason);
	}

	// The one guard against every escape shape at once: an absolute path, a `..` segment,
	// or a symlinked
	// ancestor resolves outside the root here, and nothing outside the root is ever
	// written.
	private void materialize(Path root, MultipartFile file, String prefix, List<UploadAgentSpecsResponse.Failed> failed)
			throws IOException {
		String raw = (file.getOriginalFilename() == null) ? "" : file.getOriginalFilename().replace('\\', '/');
		String shown = raw.isBlank() ? "(part named '" + file.getName() + "' without a filename)" : raw;
		String relative = stripPrefix(raw, prefix);
		if (relative.isBlank()) {
			failed.add(new UploadAgentSpecsResponse.Failed(shown, "The part carries no usable filename."));
			return;
		}
		Path target;
		try {
			target = root.resolve(relative).normalize();
		}
		catch (InvalidPathException ex) {
			failed.add(new UploadAgentSpecsResponse.Failed(shown, "Not a valid path: " + relative));
			return;
		}
		if (!target.startsWith(root)) {
			failed.add(new UploadAgentSpecsResponse.Failed(shown, "Path escapes the upload directory: " + relative));
			return;
		}
		try {
			if (target.getFileName() == null || Files.isDirectory(target)) {
				failed.add(new UploadAgentSpecsResponse.Failed(shown, "Not a writable file path: " + relative));
				return;
			}
			Files.createDirectories(target.getParent());
			Files.write(target, file.getBytes());
		}
		catch (IOException ex) {
			// A colliding name or filesystem refusal is this file's failure, not the
			// folder's. The text names
			// the temp file it tried to write, so it goes to the log and the client sees
			// it stripped.
			log.warn("Uploaded part {} could not be written", target, ex);
			failed.add(new UploadAgentSpecsResponse.Failed(shown, withoutTempRoot(messageOf(ex), root)));
		}
	}

	private List<Path> findMultiAgentSpecDirs(Path root) throws IOException {
		try (Stream<Path> walk = Files.walk(root)) {
			return walk.filter((p) -> "agents.yml".equals(p.getFileName().toString()))
				.filter(Files::isRegularFile)
				.map(Path::getParent)
				.distinct()
				.sorted(Comparator.comparing((Path p) -> display(root, p)))
				.toList();
		}
	}

	// A member of a multi-agent specification imports with it and never on its own, so
	// every
	// manifest.yml directory at or under an agents.yml directory is out of the scan.
	private List<Path> findAgentDirs(Path root, List<Path> multiAgentSpecDirs) throws IOException {
		try (Stream<Path> walk = Files.walk(root)) {
			return walk.filter((p) -> "manifest.yml".equals(p.getFileName().toString()))
				.filter(Files::isRegularFile)
				.map(Path::getParent)
				.distinct()
				.filter((dir) -> multiAgentSpecDirs.stream().noneMatch((ap) -> dir.equals(ap) || dir.startsWith(ap)))
				.sorted(Comparator.comparing((Path p) -> display(root, p)))
				.toList();
		}
	}

	// Any problem is a failed entry and never aborts the folder.
	private void importAgent(Path root, Path dir, String prefix, List<UploadAgentSpecsResponse.Imported> imported,
			List<UploadAgentSpecsResponse.Failed> failed) {
		String path = display(root, dir);
		String name = null;
		try {
			AgentSpec spec = this.reader.read(dir);
			name = spec.name();
			if (name == null || name.isBlank()) {
				failed.add(new UploadAgentSpecsResponse.Failed(agentLabel(path, null, prefix),
						"The agent spec has no name."));
				return;
			}
			String goalProblem = FlowValidator.goalOutputIssue(spec);
			if (goalProblem != null) {
				failed.add(new UploadAgentSpecsResponse.Failed(agentLabel(path, name, prefix), goalProblem));
				return;
			}
			List<String> issues = SpecValidation.issuesOf(spec);
			if (!issues.isEmpty()) {
				failed.add(new UploadAgentSpecsResponse.Failed(agentLabel(path, name, prefix),
						"The agent spec is not valid: " + String.join("; ", issues)));
				return;
			}
			ProcessStore.AgentSpecRecord record = this.store.saveAgentSpec(spec);
			String stored = (record != null) ? record.name() : name;
			captureSkillFiles(dir, stored);
			imported.add(new UploadAgentSpecsResponse.Imported(stored, path, false));
		}
		catch (IOException | RuntimeException ex) {
			// One unreadable or invalid agent never aborts the folder. Its text may name
			// a file inside the server's temp directory, so it goes to the log in full
			// and to the client with that directory replaced by the path inside the
			// upload.
			log.warn("Uploaded agent {} could not be read", dir, ex);
			failed.add(new UploadAgentSpecsResponse.Failed(agentLabel(path, name, prefix),
					withoutTempRoot(messageOf(ex), root)));
		}
	}

	// Any problem is a failed entry and never aborts the folder, as for a single agent.
	private void importMultiAgentSpec(Path root, Path dir, String prefix,
			List<UploadAgentSpecsResponse.Imported> imported, List<UploadAgentSpecsResponse.Failed> failed) {
		String path = display(root, dir);
		String name = null;
		try {
			MultiAgentSpec spec = this.multiAgentSpecReader.read(dir);
			name = spec.process();
			if (name == null || name.isBlank()) {
				failed.add(new UploadAgentSpecsResponse.Failed(agentLabel(path, null, prefix),
						"The multi-agent-spec has no name."));
				return;
			}
			List<String> issues = SpecValidation.issuesOf(spec);
			if (!issues.isEmpty()) {
				failed.add(new UploadAgentSpecsResponse.Failed(agentLabel(path, name, prefix),
						"The multi-agent-spec is not valid: " + String.join("; ", issues)));
				return;
			}
			ProcessStore.MultiAgentSpecRecord record = this.store.saveMultiAgentSpec(spec);
			String stored = (record != null) ? record.name() : name;
			imported.add(new UploadAgentSpecsResponse.Imported(stored, path, true));
		}
		catch (IOException | RuntimeException ex) {
			log.warn("Uploaded multi-agent-spec {} could not be read", dir, ex);
			failed.add(new UploadAgentSpecsResponse.Failed(agentLabel(path, name, prefix),
					withoutTempRoot(messageOf(ex), root)));
		}
	}

	// Best-effort: a failed capture leaves the agent imported — and it must run before
	// the upload tree is deleted.
	private void captureSkillFiles(Path dir, String name) {
		try {
			this.store.saveAgentSpecFiles(name, AgentSpecSkillFiles.capture(dir));
		}
		catch (IOException | RuntimeException ex) {
			log.warn("Skill files for agent {} could not be captured", name, ex);
		}
	}

	private static String prefixHead(String prefix) {
		if (prefix == null) {
			return "";
		}
		return prefix.replace('\\', '/').replaceAll("^/+", "").replaceAll("/+$", "");
	}

	private static String stripPrefix(String relative, String prefix) {
		String head = prefixHead(prefix);
		if (head.isBlank()) {
			return relative;
		}
		return relative.startsWith(head + "/") ? relative.substring(head.length() + 1) : relative;
	}

	// An agent in a multi-agent folder is its own subfolder, which is what the client
	// named. One at the root
	// — the usual single-spec pick, whose folder name the prefix absorbed — has no
	// relative path to show, so
	// it is named by its spec or by the picked folder.
	private static String agentLabel(String path, String specName, String prefix) {
		if (!ROOT_DISPLAY.equals(path)) {
			return path;
		}
		if (specName != null && !specName.isBlank()) {
			return specName;
		}
		String head = prefixHead(prefix);
		return head.isBlank() ? ROOT_DISPLAY : head;
	}

	private static String display(Path root, Path entry) {
		Path relative = root.relativize(entry);
		String shown = relative.toString().replace('\\', '/');
		return shown.isBlank() ? ROOT_DISPLAY : shown;
	}

	// Reasons must not leak the server's temp root — rewrite to the file's path within
	// the upload so the reason still names it.
	private static String withoutTempRoot(String text, Path root) {
		String absolute = root.toString();
		if (!text.contains(absolute)) {
			return text;
		}
		return text.replace(absolute + "/", "").replace(absolute, ROOT_DISPLAY);
	}

	private static String messageOf(Throwable ex) {
		return (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
	}

	private static void deleteTree(Path root) {
		try (Stream<Path> files = Files.walk(root)) {
			files.sorted(Comparator.reverseOrder()).forEach((p) -> {
				try {
					Files.deleteIfExists(p);
				}
				catch (IOException ignored) {
					// Best-effort cleanup of the temp upload directory.
				}
			});
		}
		catch (IOException ignored) {
			// Best-effort cleanup.
		}
	}

}
