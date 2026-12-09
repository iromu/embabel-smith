/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.rest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.embabel.smith.common.io.AgentSpecReader;
import com.embabel.smith.common.io.AgentsPackReader;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.model.AgentsPack;
import com.embabel.smith.studio.generate.FlowValidator;
import com.embabel.smith.studio.rest.dto.UploadPacksResponse;
import com.embabel.smith.studio.store.PackSkillFiles;
import com.embabel.smith.studio.store.ProcessStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MultipartFile;

/**
 * Upload import for the studio's file toolbar: a multipart request carrying a whole
 * folder of agent packs from the user's machine. Unlike the server-path
 * {@code POST /api/store/packs/import}, which ingests one directory the server can
 * already see, this accepts the files themselves — each part's filename is its path
 * relative to the picked folder — so a multi-agent folder imports in one action. Offline:
 * no model call.
 *
 * <p>
 * The tree is scanned recursively for {@code manifest.yml}; each directory holding one is
 * one agent, read with the shared {@link AgentSpecReader} and guarded by the same goal
 * check as the other store paths. One bad agent never aborts the folder — it lands in
 * {@code failed} with its reason and the scan continues. A directory holding
 * {@code process.yml} is one agents-pack: it imports as a single multi-agent pack through
 * the shared {@link AgentsPackReader}, and its member folders are not imported
 * separately.
 *
 * <p>
 * The relative paths come from an untrusted client, so every one is resolved under a
 * private temp root and refused into {@code failed} — never written outside it — unless
 * it stays inside the root after normalization. The root is deleted whichever way the
 * request ends.
 *
 * <p>
 * A {@code failed} entry speaks the client's language on both sides: {@code path} names
 * the agent the client can still point at (its own relative path, else the pack's name,
 * else the picked folder), and {@code reason} never carries the server's temp directory —
 * text mentioning a file inside the upload is rewritten to that file's path within the
 * upload, and the original is logged for the operator.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class PackUploadController {

	private static final Logger log = LoggerFactory.getLogger(PackUploadController.class);

	// An agent pack is a handful of YAML files and the largest multi-agent folder here
	// holds about eight
	// packs, so 400 sits an order of magnitude above any real spec folder and far below a
	// hostile upload.
	private static final int MAX_FILES = 400;

	/** How the root of the materialized tree is reported when nothing better is known. */
	private static final String ROOT_DISPLAY = ".";

	private final ProcessStore store;

	private final AgentSpecReader reader = new AgentSpecReader();

	private final AgentsPackReader agentsPackReader = new AgentsPackReader();

	public PackUploadController(ProcessStore store) {
		this.store = store;
	}

	/**
	 * Imports every agent pack carried by an uploaded folder.
	 * @param files the folder's files; each part's filename is its path relative to the
	 * picked folder, e.g. {@code ui-verify-pack/manifest.yml}
	 * @param prefix an optional leading directory segment stripped from every relative
	 * path before grouping (browsers differ on whether the picked folder's own name leads
	 * the paths)
	 * @return the per-pack outcome: imported, failed, and a folder-level error when the
	 * upload holds no pack at all
	 */
	@PostMapping("/api/store/packs/upload")
	public UploadPacksResponse uploadPacks(@RequestParam("files") MultipartFile[] files,
			@RequestParam(name = "prefix", required = false) String prefix) {
		if (files.length == 0) {
			return UploadPacksResponse.failed("No files received.");
		}
		if (files.length > MAX_FILES) {
			return UploadPacksResponse
				.failed("Upload rejected: " + files.length + " files exceeds the cap of " + MAX_FILES + ".");
		}
		Path root;
		try {
			root = Files.createTempDirectory("smith-upload-");
		}
		catch (IOException ex) {
			return UploadPacksResponse.failed("Could not prepare the upload directory: " + ex.getMessage());
		}
		try {
			List<UploadPacksResponse.Failed> failed = new ArrayList<>();
			for (MultipartFile file : files) {
				materialize(root, file, prefix, failed);
			}
			List<Path> agentsPackDirs = findAgentsPackDirs(root);
			List<Path> agentDirs = findAgentDirs(root, agentsPackDirs);
			if (agentsPackDirs.isEmpty() && agentDirs.isEmpty()) {
				return UploadPacksResponse.noAgentsFound(
						"No agent pack found in the upload: no manifest.yml or process.yml in any folder of it.",
						failed);
			}
			List<UploadPacksResponse.Imported> imported = new ArrayList<>();
			for (Path dir : agentsPackDirs) {
				importAgentsPack(root, dir, prefix, imported, failed);
			}
			for (Path dir : agentDirs) {
				importAgent(root, dir, prefix, imported, failed);
			}
			return UploadPacksResponse.of(imported, failed);
		}
		catch (IOException ex) {
			log.warn("Upload tree {} could not be scanned", root, ex);
			return UploadPacksResponse
				.failed(withoutTempRoot("Failed to process the upload: " + ex.getMessage(), root));
		}
		finally {
			deleteTree(root);
		}
	}

	/**
	 * A part over the configured size limit never reaches the method, so report it in the
	 * outcome shape.
	 * @param ex the multipart failure
	 * @return the failed response
	 */
	@ExceptionHandler(MultipartException.class)
	public UploadPacksResponse uploadRejected(MultipartException ex) {
		String reason = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
		return UploadPacksResponse.failed("Upload rejected: " + reason);
	}

	// The one guard against every escape shape at once: an absolute path, a `..` segment,
	// or a symlinked
	// ancestor resolves outside the root here, and nothing outside the root is ever
	// written.
	private void materialize(Path root, MultipartFile file, String prefix, List<UploadPacksResponse.Failed> failed)
			throws IOException {
		String raw = (file.getOriginalFilename() == null) ? "" : file.getOriginalFilename().replace('\\', '/');
		String shown = raw.isBlank() ? "(part named '" + file.getName() + "' without a filename)" : raw;
		String relative = stripPrefix(raw, prefix);
		if (relative.isBlank()) {
			failed.add(new UploadPacksResponse.Failed(shown, "The part carries no usable filename."));
			return;
		}
		Path target;
		try {
			target = root.resolve(relative).normalize();
		}
		catch (InvalidPathException ex) {
			failed.add(new UploadPacksResponse.Failed(shown, "Not a valid path: " + relative));
			return;
		}
		if (!target.startsWith(root)) {
			failed.add(new UploadPacksResponse.Failed(shown, "Path escapes the upload directory: " + relative));
			return;
		}
		try {
			if (target.getFileName() == null || Files.isDirectory(target)) {
				failed.add(new UploadPacksResponse.Failed(shown, "Not a writable file path: " + relative));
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
			failed.add(new UploadPacksResponse.Failed(shown, withoutTempRoot(messageOf(ex), root)));
		}
	}

	private List<Path> findAgentsPackDirs(Path root) throws IOException {
		try (Stream<Path> walk = Files.walk(root)) {
			return walk.filter((p) -> "process.yml".equals(p.getFileName().toString()))
				.filter(Files::isRegularFile)
				.map(Path::getParent)
				.distinct()
				.sorted(Comparator.comparing((Path p) -> display(root, p)))
				.toList();
		}
	}

	// A member of an agents-pack imports with it and never on its own, so every
	// manifest.yml directory at or under a process.yml directory is out of the scan.
	private List<Path> findAgentDirs(Path root, List<Path> agentsPackDirs) throws IOException {
		try (Stream<Path> walk = Files.walk(root)) {
			return walk.filter((p) -> "manifest.yml".equals(p.getFileName().toString()))
				.filter(Files::isRegularFile)
				.map(Path::getParent)
				.distinct()
				.filter((dir) -> agentsPackDirs.stream().noneMatch((ap) -> dir.equals(ap) || dir.startsWith(ap)))
				.sorted(Comparator.comparing((Path p) -> display(root, p)))
				.toList();
		}
	}

	// Any problem is a failed entry and never aborts the folder.
	private void importAgent(Path root, Path dir, String prefix, List<UploadPacksResponse.Imported> imported,
			List<UploadPacksResponse.Failed> failed) {
		String path = display(root, dir);
		String name = null;
		try {
			AgentSpec pack = this.reader.read(dir);
			name = pack.name();
			if (name == null || name.isBlank()) {
				failed
					.add(new UploadPacksResponse.Failed(agentLabel(path, null, prefix), "The agent pack has no name."));
				return;
			}
			String goalProblem = FlowValidator.goalOutputIssue(pack);
			if (goalProblem != null) {
				failed.add(new UploadPacksResponse.Failed(agentLabel(path, name, prefix), goalProblem));
				return;
			}
			ProcessStore.PackRecord record = this.store.savePack(pack);
			String stored = (record != null) ? record.name() : name;
			captureSkillFiles(dir, stored);
			imported.add(new UploadPacksResponse.Imported(stored, path, false));
		}
		catch (IOException | RuntimeException ex) {
			// One unreadable or invalid agent never aborts the folder. Its text may name
			// a file inside the server's temp directory, so it goes to the log in full
			// and to the client with that directory replaced by the path inside the
			// upload.
			log.warn("Uploaded agent {} could not be read", dir, ex);
			failed.add(new UploadPacksResponse.Failed(agentLabel(path, name, prefix),
					withoutTempRoot(messageOf(ex), root)));
		}
	}

	// Any problem is a failed entry and never aborts the folder, as for a single agent.
	private void importAgentsPack(Path root, Path dir, String prefix, List<UploadPacksResponse.Imported> imported,
			List<UploadPacksResponse.Failed> failed) {
		String path = display(root, dir);
		String name = null;
		try {
			AgentsPack pack = this.agentsPackReader.read(dir);
			name = pack.process();
			if (name == null || name.isBlank()) {
				failed.add(
						new UploadPacksResponse.Failed(agentLabel(path, null, prefix), "The agents-pack has no name."));
				return;
			}
			ProcessStore.AgentsPackRecord record = this.store.saveAgentsPack(pack);
			String stored = (record != null) ? record.name() : name;
			imported.add(new UploadPacksResponse.Imported(stored, path, true));
		}
		catch (IOException | RuntimeException ex) {
			log.warn("Uploaded agents-pack {} could not be read", dir, ex);
			failed.add(new UploadPacksResponse.Failed(agentLabel(path, name, prefix),
					withoutTempRoot(messageOf(ex), root)));
		}
	}

	/**
	 * Stores one imported agent's {@code skills/} files beside it, so the SKILL box can
	 * edit them. Best-effort, as on the server-path import: a capture that fails leaves
	 * the agent imported and says so in the log, because the agent itself has already
	 * been read and stored. The upload tree is deleted after the scan, so this runs while
	 * the files are still there.
	 * @param dir the agent's directory inside the upload tree.
	 * @param name the stored agent's name.
	 */
	private void captureSkillFiles(Path dir, String name) {
		try {
			this.store.savePackFiles(name, PackSkillFiles.capture(dir));
		}
		catch (IOException | RuntimeException ex) {
			log.warn("Skill files for agent {} could not be captured", name, ex);
		}
	}

	/**
	 * The configured prefix as the leading path segment it names, without surrounding
	 * slashes.
	 * @param prefix the configured leading segment, or null.
	 * @return the segment, empty when no usable prefix was given.
	 */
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
	// — the usual single-pack pick, whose folder name the prefix absorbed — has no
	// relative path to show, so
	// it is named by its pack or by the picked folder.
	private static String agentLabel(String path, String packName, String prefix) {
		if (!ROOT_DISPLAY.equals(path)) {
			return path;
		}
		if (packName != null && !packName.isBlank()) {
			return packName;
		}
		String head = prefixHead(prefix);
		return head.isBlank() ? ROOT_DISPLAY : head;
	}

	private static String display(Path root, Path entry) {
		Path relative = root.relativize(entry);
		String shown = relative.toString().replace('\\', '/');
		return shown.isBlank() ? ROOT_DISPLAY : shown;
	}

	// A client must not learn the server's filesystem layout, and an exception naming the
	// file it failed on
	// names it absolutely (/tmp/smith-upload-42/goal.yml). Dropping the root prefix keeps
	// the useful half as
	// a path inside the upload, so the reason still says which file went wrong.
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
