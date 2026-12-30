/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.docs;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

import jakarta.annotation.PreDestroy;
import org.iromu.embabel.smith.studio.docs.UploadDocsResponse.Doc;
import org.iromu.embabel.smith.studio.docs.UploadDocsResponse.Rejected;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MultipartFile;

/**
 * The document half of the builder's input: files picked on the user's computer arrive
 * here, and the response's path is what the discover, extract, generate and build
 * endpoints read from.
 */
@RestController
public class DocsUploadController {

	private static final Logger log = LoggerFactory.getLogger(DocsUploadController.class);

	// Below the connector's 450-part cap and the same order of magnitude as the spec
	// upload's guard:
	// a document folder holds a handful of files, and the guard — not the connector — is
	// what refuses
	// an oversized upload, with a named reason.
	private static final int MAX_FILES = 400;

	/**
	 * The document extensions, the same set {@code BlueprintLoader} assembles a corpus
	 * from.
	 */
	private static final List<String> DOC_EXTENSIONS = List.of(".md", ".markdown", ".txt");

	/** How the root of the materialized tree is reported when nothing better is known. */
	private static final String ROOT_DISPLAY = ".";

	// An upload outlives its request: discover, extract, generate and build each read the
	// directory by path in later requests. The directories go at shutdown, and with them
	// whatever the OS clears from the temp root after an ungraceful stop.
	private final List<Path> uploads = new CopyOnWriteArrayList<>();

	@PostMapping("/api/docs/upload")
	public UploadDocsResponse upload(@RequestParam("files") MultipartFile[] files) {
		if (files.length == 0) {
			return UploadDocsResponse.failed("No files received.");
		}
		if (files.length > MAX_FILES) {
			return UploadDocsResponse
				.failed("Upload rejected: " + files.length + " files exceeds the cap of " + MAX_FILES + ".");
		}
		Path root;
		try {
			root = Files.createTempDirectory("embabel-smith-docs-");
		}
		catch (IOException ex) {
			return UploadDocsResponse.failed("Could not prepare the upload directory: " + messageOf(ex));
		}
		List<Doc> docs = new ArrayList<>();
		List<Rejected> rejected = new ArrayList<>();
		try {
			for (MultipartFile file : files) {
				materialize(root, file, docs, rejected);
			}
		}
		catch (IOException ex) {
			log.warn("Upload tree {} could not be scanned", root, ex);
			deleteTree(root);
			return UploadDocsResponse.failed("Failed to process the upload: " + withoutTempRoot(messageOf(ex), root));
		}
		if (docs.isEmpty()) {
			deleteTree(root);
			return UploadDocsResponse.failed(noDocumentsMessage(rejected));
		}
		this.uploads.add(root);
		return UploadDocsResponse.of(root.toString(), docs, rejected);
	}

	@PreDestroy
	void deleteUploads() {
		this.uploads.forEach(DocsUploadController::deleteTree);
		this.uploads.clear();
	}

	// The container resolves the multipart body before the request is mapped, so a
	// parsing refusal
	// never reaches this handler; it answers the multipart exceptions raised inside the
	// handler call.
	@ExceptionHandler(MultipartException.class)
	public UploadDocsResponse uploadRejected(MultipartException ex) {
		return UploadDocsResponse.failed("Upload rejected: " + messageOf(ex));
	}

	// The one guard against every escape shape at once: an absolute path, a `..` segment,
	// or a
	// symlinked ancestor resolves outside the root here, and nothing outside the root is
	// ever written.
	private void materialize(Path root, MultipartFile file, List<Doc> docs, List<Rejected> rejected)
			throws IOException {
		String raw = (file.getOriginalFilename() == null) ? "" : file.getOriginalFilename().replace('\\', '/');
		String shown = raw.isBlank() ? "(part named '" + file.getName() + "' without a filename)" : raw;
		if (raw.isBlank()) {
			rejected.add(new Rejected(shown, "The part carries no usable filename."));
			return;
		}
		if (!isDoc(shown)) {
			rejected.add(new Rejected(shown, "Not a document: only .md, .markdown and .txt are read."));
			return;
		}
		Path target;
		try {
			target = root.resolve(raw).normalize();
		}
		catch (InvalidPathException ex) {
			rejected.add(new Rejected(shown, "Not a valid path: " + raw));
			return;
		}
		if (!target.startsWith(root)) {
			rejected.add(new Rejected(shown, "Path escapes the upload directory: " + raw));
			return;
		}
		try {
			if (target.getFileName() == null || Files.isDirectory(target)) {
				rejected.add(new Rejected(shown, "Not a writable file path: " + raw));
				return;
			}
			Files.createDirectories(target.getParent());
			Files.write(target, file.getBytes());
			docs.add(new Doc(display(root, target), Files.readString(target, StandardCharsets.UTF_8).length()));
		}
		catch (IOException ex) {
			// A colliding name or filesystem refusal is this file's failure, not the
			// upload's; the text
			// may name the temp directory, so it goes to the log in full and to the
			// client with that
			// directory replaced by the path inside the upload.
			log.warn("Uploaded part {} could not be written", target, ex);
			rejected.add(new Rejected(shown, withoutTempRoot(messageOf(ex), root)));
		}
	}

	private static boolean isDoc(String name) {
		String lower = name.toLowerCase();
		return DOC_EXTENSIONS.stream().anyMatch(lower::endsWith);
	}

	private static String noDocumentsMessage(List<Rejected> rejected) {
		if (rejected.isEmpty()) {
			return "No document files (.md/.markdown/.txt) in the upload.";
		}
		StringBuilder sb = new StringBuilder(
				"No document files (.md/.markdown/.txt) in the upload; " + rejected.size() + " set aside:");
		for (Rejected entry : rejected) {
			sb.append(' ').append(entry.name()).append(": ").append(entry.reason());
		}
		return sb.toString();
	}

	private static String display(Path root, Path entry) {
		String shown = root.relativize(entry).toString().replace('\\', '/');
		return shown.isBlank() ? ROOT_DISPLAY : shown;
	}

	// Reasons must not leak the server's temp root — rewrite to the file's path within
	// the upload so
	// the reason still names it.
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
