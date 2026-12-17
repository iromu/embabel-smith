/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.source;

import java.nio.file.Path;

import org.iromu.embabel.smith.specsource.FolderSpecSource;
import org.iromu.embabel.smith.specsource.GitSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;

public final class Sources {

	private Sources() {
	}

	public static SpecSource parse(String uri, Path cacheRoot) {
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
			case "git" -> parseGit(uri, rest, cacheRoot);
			default ->
				throw new IllegalArgumentException("spec source URI '" + uri + "' has unknown scheme '" + scheme + "'");
		};
	}

	private static SpecSource parseGit(String uri, String rest, Path cacheRoot) {
		int hash = rest.indexOf('#');
		if (hash < 0) {
			return new GitSpecSource(uri, rest, null, cacheRoot);
		}
		String url = rest.substring(0, hash);
		String ref = rest.substring(hash + 1);
		if (url.isBlank() || ref.isBlank()) {
			throw new IllegalArgumentException("spec source URI '" + uri + "' is malformed around '#'");
		}
		return new GitSpecSource(uri, url, ref, cacheRoot);
	}

	/**
	 * The URI scheme as a short kind label ({@code folder} or {@code git}).
	 * @param uri the source URI to classify.
	 * @return the scheme as a kind label, or {@code unknown} when the URI has none.
	 */
	static String kind(String uri) {
		int colon = uri.indexOf(':');
		return (colon > 0) ? uri.substring(0, colon) : "unknown";
	}

}
