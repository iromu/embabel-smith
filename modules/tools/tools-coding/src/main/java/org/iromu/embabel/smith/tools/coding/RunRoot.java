/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * The one directory every tool this addon publishes is confined to. Upstream's own check
 * is lexical only — it never follows a link — so containment is decided here by comparing
 * real paths. The root is a boot-time value: a tool bean is shared by every run in the
 * process, so a run-rewritable root would be mutable shared state.
 *
 * @author Ivan Rodriguez
 */
public final class RunRoot {

	private final Path declared;

	// What a candidate's real path is compared to.
	private final Path real;

	private RunRoot(Path declared, Path real) {
		this.declared = declared;
		this.real = real;
	}

	public static RunRoot of(String configuredRoot) {
		String value = (configuredRoot != null) ? configuredRoot.trim() : "";
		Path base = value.isEmpty() ? Paths.get(System.getProperty("user.dir")) : Paths.get(value);
		try {
			Path declared = base.toAbsolutePath().normalize();
			return new RunRoot(declared, realPath(declared));
		}
		catch (IllegalArgumentException | UnsupportedOperationException | IOException ex) {
			throw new IllegalStateException("embabel-smith.tools.coding.root='" + configuredRoot
					+ "' is not a usable run root: " + ex.getMessage(), ex);
		}
	}

	public Path path() {
		return this.declared;
	}

	public Path realPath() {
		return this.real;
	}

	// Two comparisons, not one: the lexical one upstream already makes, then the real
	// one that catches a link inside the root pointing outside it.
	public Path resolve(String path) {
		String requested = (path != null) ? path.trim() : "";
		Path candidate;
		try {
			candidate = requested.isEmpty() ? this.declared : this.declared.resolve(requested).normalize();
		}
		catch (InvalidPathException ex) {
			throw new EscapesRootException(refusal(requested, "it is not a valid path: " + ex.getReason()));
		}
		if (!candidate.startsWith(this.declared)) {
			throw new EscapesRootException(refusal(requested, "it resolves to " + candidate + " outside the root"));
		}
		final Path resolved;
		try {
			resolved = realPath(candidate);
		}
		catch (IOException ex) {
			// Refused rather than waved through: the lexical answer is the one upstream
			// already gives, so returning the candidate would report a link check that
			// never ran. A dangling link is the ordinary way to arrive here.
			throw new EscapesRootException(refusal(requested,
					"its real path could not be read, so its links cannot be checked: " + ex.getMessage()));
		}
		if (!resolved.startsWith(this.real)) {
			throw new EscapesRootException(
					refusal(requested, "it resolves through a link to " + resolved + ", which is outside the root"));
		}
		return candidate;
	}

	public String refusal(String requested, String reason) {
		return "refusing '" + requested + "': " + reason + " [path=" + requested + ", root=" + this.declared + "]";
	}

	@Override
	public String toString() {
		return this.declared.toString();
	}

	// For a path that does not exist yet — the target of a create — the nearest existing
	// ancestor is resolved, because that is the ancestor's links a later write goes
	// through.
	private static Path realPath(Path candidate) throws IOException {
		Path existing = candidate;
		StringBuilder pending = new StringBuilder();
		while (existing != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
			if (pending.length() > 0) {
				pending.insert(0, '/');
			}
			pending.insert(0, existing.getFileName());
			existing = existing.getParent();
		}
		if (existing == null) {
			return candidate;
		}
		Path anchor = existing.toRealPath();
		return (pending.length() != 0) ? anchor.resolve(pending.toString()).normalize() : anchor;
	}

	/**
	 * A path that would take a tool outside the run root. It is a refusal rather than a
	 * failure, so the tools report it as a tool error naming the path and the root rather
	 * than letting the run die on an exception.
	 */
	public static final class EscapesRootException extends RuntimeException {

		private static final long serialVersionUID = 1L;

		EscapesRootException(String message) {
			super(message);
		}

	}

}
