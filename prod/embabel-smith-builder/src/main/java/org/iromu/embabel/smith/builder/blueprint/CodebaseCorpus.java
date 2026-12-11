/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.blueprint;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Documents and source get separate shares of the cap: a common pool would let documents
 * crowd their own code out.
 */
public class CodebaseCorpus {

	/**
	 * Per-file bound, in characters. One oversized generated or vendored file must not
	 * consume the corpus on its own.
	 */
	static final int MAX_FILE_CHARS = 20_000;

	// A character is at most four UTF-8 bytes, so this always covers the per-file
	// character bound without reading a megabyte-sized dump whole.
	private static final int MAX_FILE_BYTES = MAX_FILE_CHARS * 4;

	/** Total bound on the corpus this loader assembles, in characters (~200K). */
	static final int MAX_CHARS = 200_000;

	/**
	 * The share of {@link #MAX_CHARS} the documents may take. Source gets whatever the
	 * documents leave, and the documents cannot take more than this.
	 */
	static final int DOC_SHARE = MAX_CHARS / 2;

	/**
	 * Directory names that hold build output, dependencies or tooling state rather than
	 * code.
	 */
	private static final Set<String> SKIPPED_DIRECTORIES = Set.of(".git", ".gradle", ".idea", ".next", ".venv",
			"__pycache__", "build", "coverage", "dist", "node_modules", "out", "target", "venv", "vendor");

	/** Extensions treated as documentation, and read before any source file. */
	private static final Set<String> DOCUMENT_EXTENSIONS = Set.of("adoc", "markdown", "md", "rst", "txt");

	/**
	 * Extensions treated as source. An allowlist rather than a denylist because the
	 * alternative reads every binary in the repository — an allowlist's only failure mode
	 * is a language nobody added yet.
	 */
	private static final Set<String> SOURCE_EXTENSIONS = Set.of("c", "cc", "cpp", "cs", "css", "go", "gradle", "groovy",
			"h", "hpp", "html", "java", "js", "jsx", "kt", "kts", "py", "rb", "rs", "scala", "sh", "sql", "swift",
			"toml", "ts", "tsx", "vue", "xml", "yaml", "yml");

	public Corpus load(Path root) {
		if (!Files.isDirectory(root)) {
			throw new IllegalArgumentException("Not a directory: " + root);
		}
		List<Path> files;
		try (Stream<Path> walk = Files.walk(root)) {
			Path realRoot = root.toRealPath();
			files = walk.filter(Files::isRegularFile)
				.filter(CodebaseCorpus::isRecognised)
				.filter((path) -> staysInside(realRoot, path))
				.filter((path) -> !underSkippedDirectory(root, path))
				.sorted(Comparator.comparing((Path path) -> root.relativize(path).toString().toLowerCase(Locale.ROOT)))
				.toList();
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to read the codebase under " + root + ": " + ex.getMessage(), ex);
		}
		if (files.isEmpty()) {
			throw new IllegalArgumentException("No source files or documents with a recognised extension under " + root
					+ " — pass --subdir to narrow the corpus to the part that holds them.");
		}
		List<Path> documents = files.stream().filter(CodebaseCorpus::isDocument).toList();
		List<Path> source = files.stream().filter((path) -> !isDocument(path)).toList();
		CorpusBuilder corpus = new CorpusBuilder();
		corpus.appendAll(root, documents, DOC_SHARE);
		corpus.appendAll(root, source, MAX_CHARS);
		return new Corpus(corpus.text.toString().strip(), corpus.included, corpus.omitted);
	}

	private static boolean isRecognised(Path file) {
		String extension = extensionOf(file);
		return DOCUMENT_EXTENSIONS.contains(extension) || SOURCE_EXTENSIONS.contains(extension);
	}

	private static boolean isDocument(Path file) {
		return DOCUMENT_EXTENSIONS.contains(extensionOf(file));
	}

	private static String extensionOf(Path file) {
		String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
		int dot = name.lastIndexOf('.');
		return (dot < 0) ? "" : name.substring(dot + 1);
	}

	private static boolean underSkippedDirectory(Path root, Path file) {
		for (Path segment : root.relativize(file)) {
			if (SKIPPED_DIRECTORIES.contains(segment.toString())) {
				return true;
			}
		}
		return false;
	}

	// A clone can carry a symlink aimed at a private key, and the corpus leaves the
	// machine to the model — so the resolved path, not the link, decides.
	private static boolean staysInside(Path realRoot, Path file) {
		try {
			return file.toRealPath().startsWith(realRoot);
		}
		catch (IOException ex) {
			// A link with nothing at the end of it has no body to put in the corpus.
			return false;
		}
	}

	private static final class CorpusBuilder {

		private final StringBuilder text = new StringBuilder();

		private int included;

		private int omitted;

		private void appendAll(Path root, List<Path> files, int cap) {
			for (int file = 0; file < files.size(); file++) {
				Path path = files.get(file);
				String header = "\n\n--- " + root.relativize(path).toString().replace('\\', '/') + " ---\n";
				if (this.text.length() + header.length() > cap) {
					// The corpus only ever grows, so once a path label no longer fits,
					// nothing behind it can fit either. Count the rest and stop, rather
					// than opening thousands of files a monorepo has left after the cap.
					this.omitted += files.size() - file;
					return;
				}
				append(path, header, cap);
			}
		}

		private void append(Path file, String header, int cap) {
			String body = read(file);
			if (body.length() > MAX_FILE_CHARS) {
				body = body.substring(0, MAX_FILE_CHARS) + "\n[... file truncated ...]";
			}
			if (this.text.length() + header.length() + body.length() > cap) {
				this.omitted++;
				return;
			}
			this.text.append(header).append(body);
			this.included++;
		}

		private static String read(Path file) {
			try (InputStream in = Files.newInputStream(file)) {
				return new String(in.readNBytes(MAX_FILE_BYTES), StandardCharsets.UTF_8);
			}
			catch (IOException ex) {
				throw new IllegalStateException("Failed to read " + file + ": " + ex.getMessage(), ex);
			}
		}

	}

	public record Corpus(String text, int filesIncluded, int filesOmitted) {
	}

}
