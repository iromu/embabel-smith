/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specsource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationIssue;
import org.iromu.embabel.smith.specformat.validation.ValidationResult;

/**
 * The root is a spec library — its own manifest.yml is never consulted.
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
		List<ResolvedSpec> specs = new ArrayList<>();
		List<String> warnings = new ArrayList<>();
		for (Path candidate : subdirectories(this.root)) {
			if (!Files.isRegularFile(candidate.resolve("manifest.yml"))) {
				continue;
			}
			ValidationResult result = this.validator.validate(candidate);
			if (result.isValid()) {
				specs.add(
						new ResolvedSpec(candidate, readName(candidate), AgentSpecContentHasher.hash(candidate), true));
			}
			else {
				warnings.add("agent specification '" + candidate.getFileName() + "' failed validation: "
						+ result.issues().stream().map(ValidationIssue::message).toList());
			}
		}
		if (specs.isEmpty()) {
			warnings.add("no valid agent specs found in folder source " + this.root);
		}
		return new ResolvedSpecSource(new ResolvedSpecSource.Origin(this.uri, this.root), specs, warnings);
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
			throw new UncheckedIOException("cannot read manifest of validated spec " + candidate, ex);
		}
	}

}
