/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.nio.file.Path;

/**
 * The one path rule every site that turns a spec-declared name — a spec, process, step,
 * type or agent name — into a filesystem path passes through: a name becomes a single
 * file or directory name under the directory its caller owns, never a path that escapes
 * it. The names arrive from model output or an HTTP body, so they are not trusted.
 *
 * @author Ivan Rodriguez
 */
public final class SpecPaths {

	private SpecPaths() {
	}

	/**
	 * Resolves {@code name} under {@code dir}, refusing a name that would escape
	 * {@code dir} or name {@code dir} itself.
	 * @param dir the directory the name belongs under
	 * @param name the spec-declared name, resolved as one path segment
	 * @return the resolved path under {@code dir}
	 * @throws IllegalArgumentException if the resolved path is not strictly under
	 * {@code dir}
	 */
	public static Path resolveUnder(Path dir, String name) {
		Path base = dir.normalize();
		Path resolved = base.resolve(name).normalize();
		if (!resolved.startsWith(base) || resolved.equals(base)) {
			throw new IllegalArgumentException(
					"refusing '" + name + "': a spec-declared name must be a single file or directory name");
		}
		return resolved;
	}

	/**
	 * Whether {@code name} is safe as a single file or directory name: it carries no path
	 * separator and is not "." or "..". The format validator reports a name outside this
	 * rule as an issue; the resolve sites enforce containment by throwing.
	 * @param name the name to check
	 * @return true if the name is one safe segment
	 */
	public static boolean isSingleSegment(String name) {
		return (name != null) && !name.contains("/") && !name.contains("\\") && !name.equals(".") && !name.equals("..");
	}

}
