/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.publish;

/**
 * The destination a build is published to, parsed from the {@code --out} source URI:
 * {@code file:<abs-path>} (alias {@code folder:}) or {@code git:<url>[#<ref>]}. The git
 * ref is optional; when absent the repository's default branch is used.
 *
 * @param type the destination kind (folder or git)
 * @param location the absolute folder path or git repository URL
 * @param ref the git branch to publish to, or null when the default branch is used
 * @author Ivan Rodriguez
 */
public record PublishTarget(Type type, String location, String ref) {

	public enum Type {

		/** Publish to a local folder. */
		FOLDER,

		/** Publish to a git repository. */
		GIT

	}

	public static PublishTarget parse(String uri) {
		if (uri == null || uri.isBlank()) {
			throw new IllegalArgumentException("source URI is empty (expected file:<abs-path> or git:<url>)");
		}
		if (uri.startsWith("file:") || uri.startsWith("folder:")) {
			String path = uri.substring(uri.indexOf(':') + 1);
			if (path.isBlank()) {
				throw new IllegalArgumentException("source URI has no path: " + uri);
			}
			return new PublishTarget(Type.FOLDER, path, null);
		}
		if (uri.startsWith("git:")) {
			String rest = uri.substring("git:".length());
			if (rest.isBlank()) {
				throw new IllegalArgumentException("git source URI has no url: " + uri);
			}
			int hash = rest.indexOf('#');
			if (hash < 0) {
				return new PublishTarget(Type.GIT, rest, null);
			}
			String url = rest.substring(0, hash);
			String ref = rest.substring(hash + 1);
			if (url.isBlank() || ref.isBlank()) {
				throw new IllegalArgumentException("git source URI is malformed around '#': " + uri);
			}
			return new PublishTarget(Type.GIT, url, ref);
		}
		throw new IllegalArgumentException("Unknown source URI scheme: " + uri + " (expected file:, folder: or git:)");
	}
}
