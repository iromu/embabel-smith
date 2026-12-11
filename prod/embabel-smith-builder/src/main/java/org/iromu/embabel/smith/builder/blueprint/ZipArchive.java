/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.blueprint;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

final class ZipArchive {

	private ZipArchive() {
	}

	/**
	 * The caller owns the returned temp directory and is expected to delete it when done.
	 */
	static Path extract(Path archive) {
		if (!Files.isRegularFile(archive)) {
			throw new IllegalArgumentException("No such archive: " + archive);
		}
		Path staging;
		try {
			staging = Files.createTempDirectory("embabel-smith-archive-");
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to create a temp dir for " + archive + ": " + ex.getMessage(), ex);
		}
		try {
			if (extractEntries(archive, staging) == 0) {
				throw new IllegalArgumentException("The archive holds no files: " + archive);
			}
			return liftWrapper(staging);
		}
		catch (IOException ex) {
			BusinessProcessDiscovery.deleteQuietly(staging);
			throw new IllegalStateException("Failed to extract " + archive + ": " + ex.getMessage(), ex);
		}
		catch (IllegalArgumentException ex) {
			BusinessProcessDiscovery.deleteQuietly(staging);
			throw ex;
		}
	}

	private static int extractEntries(Path archive, Path staging) throws IOException {
		int files = 0;
		try (ZipInputStream in = new ZipInputStream(Files.newInputStream(archive), StandardCharsets.UTF_8)) {
			for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
				Path target = targetFor(staging, entry);
				if (entry.isDirectory()) {
					Files.createDirectories(target);
					continue;
				}
				Files.createDirectories(target.getParent());
				try (OutputStream out = Files.newOutputStream(target)) {
					in.transferTo(out);
				}
				files++;
			}
		}
		return files;
	}

	private static Path targetFor(Path staging, ZipEntry entry) {
		Path target = staging.resolve(entry.getName()).normalize();
		if (!target.startsWith(staging)) {
			throw new IllegalArgumentException("Archive entry would write outside the codebase: " + entry.getName());
		}
		return target;
	}

	/**
	 * A forge archive wraps its tree in one directory; it is moved out so the returned
	 * path is all the caller must delete.
	 */
	private static Path liftWrapper(Path staging) throws IOException {
		try (Stream<Path> children = Files.list(staging)) {
			List<Path> top = children.toList();
			if (top.size() != 1 || !Files.isDirectory(top.get(0))) {
				return staging;
			}
			Path root = staging.resolveSibling(staging.getFileName() + "-repo");
			Files.move(top.get(0), root);
			Files.delete(staging);
			return root;
		}
	}

}
