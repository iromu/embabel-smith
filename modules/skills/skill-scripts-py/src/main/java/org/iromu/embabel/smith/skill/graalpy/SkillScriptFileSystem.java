/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.graalpy;

import java.io.IOException;
import java.net.URI;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.AccessMode;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.util.Map;
import java.util.Set;

import org.graalvm.polyglot.io.FileSystem;

/**
 * A {@link FileSystem} that gates the guest's file access to three roots: the skill's own
 * folder and the run's staged-input directory are readable, the run's output directory is
 * readable and writable, and every other path is refused. Relative paths resolve against
 * the skill folder, so a script's working directory is the folder it came from.
 *
 * @author Ivan Rodriguez
 */
final class SkillScriptFileSystem implements FileSystem {

	private final Path skillFolder;

	private final Path stagedDir;

	private final Path outputDir;

	SkillScriptFileSystem(Path skillFolder, Path stagedDir, Path outputDir) {
		this.skillFolder = skillFolder.toAbsolutePath().normalize();
		this.stagedDir = stagedDir.toAbsolutePath().normalize();
		this.outputDir = outputDir.toAbsolutePath().normalize();
	}

	@Override
	public Path parsePath(URI uri) {
		return Path.of(uri);
	}

	@Override
	public Path parsePath(String path) {
		return Path.of(path);
	}

	@Override
	public Path toAbsolutePath(Path path) {
		return path.isAbsolute() ? path.normalize() : this.skillFolder.resolve(path).normalize();
	}

	@Override
	public void checkAccess(Path path, Set<? extends AccessMode> modes, LinkOption... options) throws IOException {
		Path resolved = toAbsolutePath(path);
		for (AccessMode mode : modes) {
			if (!permitted(resolved, mode)) {
				throw new AccessDeniedException(resolved.toString() + ":" + mode.name());
			}
		}
		if (Files.notExists(resolved, options)) {
			throw new NoSuchFileException(resolved.toString());
		}
	}

	@Override
	public void createDirectory(Path path, FileAttribute<?>... attrs) throws IOException {
		requireWrite(path);
		Files.createDirectory(toAbsolutePath(path), attrs);
	}

	@Override
	public void delete(Path path) throws IOException {
		requireWrite(path);
		Files.delete(toAbsolutePath(path));
	}

	@Override
	public SeekableByteChannel newByteChannel(Path path, Set<? extends OpenOption> options, FileAttribute<?>... attrs)
			throws IOException {
		if (isWrite(options)) {
			requireWrite(path);
		}
		else {
			requireRead(path);
		}
		return Files.newByteChannel(toAbsolutePath(path), options, attrs);
	}

	@Override
	public DirectoryStream<Path> newDirectoryStream(Path path, DirectoryStream.Filter<? super Path> filter)
			throws IOException {
		requireRead(path);
		return Files.newDirectoryStream(toAbsolutePath(path), filter);
	}

	@Override
	public Path toRealPath(Path path, LinkOption... options) throws IOException {
		requireRead(path);
		return toAbsolutePath(path).toRealPath(options);
	}

	@Override
	public Map<String, Object> readAttributes(Path path, String attributes, LinkOption... options) throws IOException {
		requireRead(path);
		return Files.readAttributes(toAbsolutePath(path), attributes, options);
	}

	// Traversal (EXECUTE) is granted wherever a read is, so a script can walk into a
	// readable directory; only writing is held to the output directory.
	private boolean permitted(Path path, AccessMode mode) {
		boolean readable = under(path, this.stagedDir) || under(path, this.skillFolder) || under(path, this.outputDir);
		return switch (mode) {
			case READ, EXECUTE -> readable;
			case WRITE -> under(path, this.outputDir);
		};
	}

	private void requireRead(Path path) throws IOException {
		Path resolved = toAbsolutePath(path);
		if (!under(resolved, this.stagedDir) && !under(resolved, this.skillFolder)
				&& !under(resolved, this.outputDir)) {
			throw new AccessDeniedException(resolved.toString());
		}
	}

	private void requireWrite(Path path) throws IOException {
		Path resolved = toAbsolutePath(path);
		if (!under(resolved, this.outputDir)) {
			throw new AccessDeniedException(resolved.toString());
		}
	}

	private static boolean isWrite(Set<? extends OpenOption> options) {
		return options.contains(StandardOpenOption.WRITE) || options.contains(StandardOpenOption.APPEND)
				|| options.contains(StandardOpenOption.TRUNCATE_EXISTING) || options.contains(StandardOpenOption.CREATE)
				|| options.contains(StandardOpenOption.CREATE_NEW);
	}

	private static boolean under(Path path, Path root) {
		return path.startsWith(root);
	}

}
