/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specsource;

import java.nio.file.Path;

/**
 * Source URIs: {@code file:<path>} (with {@code folder:} accepted as an alias) or
 * {@code git:<url>[#ref]}.
 *
 * @author Ivan Rodriguez
 */
public interface SpecSource {

	/**
	 * Resolves this source into the agent specs it currently contains.
	 * @return the resolved source contents
	 */
	ResolvedSpecSource resolve();

	static SpecSource parse(String uri) {
		if (uri == null || uri.isBlank()) {
			throw new IllegalArgumentException("spec source URI is empty");
		}
		int colon = uri.indexOf(':');
		if (colon <= 0) {
			throw new IllegalArgumentException("spec source URI '" + uri + "' has no scheme");
		}
		String scheme = uri.substring(0, colon);
		String rest = uri.substring(colon + 1);
		if (rest.isBlank()) {
			throw new IllegalArgumentException("spec source URI '" + uri + "' has no path");
		}
		return switch (scheme) {
			case "file", "folder" -> new FolderSpecSource(uri, Path.of(rest));
			case "git" -> parseGit(uri, rest);
			default ->
				throw new IllegalArgumentException("spec source URI '" + uri + "' has unknown scheme '" + scheme + "'");
		};
	}

	private static SpecSource parseGit(String uri, String rest) {
		int hash = rest.indexOf('#');
		if (hash < 0) {
			return new GitSpecSource(uri, rest, null);
		}
		String url = rest.substring(0, hash);
		String ref = rest.substring(hash + 1);
		if (url.isBlank() || ref.isBlank()) {
			throw new IllegalArgumentException("spec source URI '" + uri + "' is malformed around '#'");
		}
		return new GitSpecSource(uri, url, ref);
	}

}
