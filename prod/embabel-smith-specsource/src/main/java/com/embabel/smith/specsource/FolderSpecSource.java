/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.specsource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.embabel.smith.common.io.AgentSpecReader;
import com.embabel.smith.common.validation.AgentSpecValidator;
import com.embabel.smith.common.validation.ValidationIssue;
import com.embabel.smith.common.validation.ValidationResult;

/**
 * A spec source rooted at a local directory. The root is a *library* of packs: each
 * immediate subdirectory holding a {@code manifest.yml} is a pack candidate and must pass
 * {@link AgentSpecValidator} structure validation to be included.
 *
 * <p>
 * Being a library is the root's only role, so a directory that is itself a pack is not
 * read as one: the root's own {@code manifest.yml} is never consulted, only its children
 * are listed. A pack addressed directly rather than through the folder that contains it
 * therefore contributes nothing and is not even named — the first way a documented run
 * command comes up empty. The run built on the empty source is what refuses, with the
 * message {@code docs/architecture/runtime.md} documents for {@code --source}; the
 * runtime's own README states the habit — a source of the packs you mean to run. The
 * {@code FolderSpecSourceTest} pins both directions of the reading: a pack is
 * discoverable through the folder that contains it, and a pack pointed at directly is not
 * discovered at all.
 * <p>
 * Deeper nesting is not scanned, and nothing warns about what that skips. The
 * repository's own corpus exercises the limit: its examples are authored both ways, some
 * directly in {@code agent-specs/} and some one level inside a folder of definitions, so
 * a source pointed at that directory finds the flat packs and passes the nested ones by
 * without a word — a pack that exists and is deployable, absent from a run that could
 * have used it. {@code FolderSpecSourceTest} pins the gap against a deeper scan of the
 * same directory, so the limit stays a stated one rather than a discovery.
 * <p>
 * Candidates that fail validation are excluded and named in the result's warnings; a root
 * with no valid packs resolves to an empty pack set plus a warning (not an error).
 *
 * @author Ivan Rodriguez
 */
public final class FolderSpecSource implements SpecSource {

	private final String uri;

	private final Path root;

	private final AgentSpecValidator validator = new AgentSpecValidator();

	private final AgentSpecReader reader = new AgentSpecReader();

	public FolderSpecSource(String uri, Path root) {
		this.uri = uri;
		this.root = root;
	}

	/**
	 * The directory this source scans.
	 * @return the directory this source scans
	 */
	public Path root() {
		return this.root;
	}

	@Override
	public ResolvedSpecSource resolve() {
		if (!Files.isDirectory(this.root)) {
			throw new SpecSourceException("folder source root does not exist or is not a directory: " + this.root
					+ " (uri: " + this.uri + ")");
		}
		List<ResolvedSpec> packs = new ArrayList<>();
		List<String> warnings = new ArrayList<>();
		for (Path candidate : subdirectories(this.root)) {
			if (!Files.isRegularFile(candidate.resolve("manifest.yml"))) {
				continue;
			}
			ValidationResult result = this.validator.validate(candidate);
			if (result.isValid()) {
				packs.add(new ResolvedSpec(candidate, readName(candidate), PackContentHasher.hash(candidate), true));
			}
			else {
				warnings.add("pack '" + candidate.getFileName() + "' failed validation: "
						+ result.issues().stream().map(ValidationIssue::message).toList());
			}
		}
		if (packs.isEmpty()) {
			warnings.add("no valid agent specs found in folder source " + this.root);
		}
		return new ResolvedSpecSource(new ResolvedSpecSource.Origin(this.uri, this.root), packs, warnings);
	}

	private List<Path> subdirectories(Path dir) {
		try (Stream<Path> stream = Files.list(dir)) {
			return stream.filter(Files::isDirectory).sorted().toList();
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot list " + dir, ex);
		}
	}

	private String readName(Path candidate) {
		try {
			return this.reader.read(candidate).manifest().name();
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot read manifest of validated pack " + candidate, ex);
		}
	}

}
