/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.graalpyspike;

import java.io.IOException;
import java.net.URI;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.AccessMode;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.util.Map;
import java.util.Set;

import org.graalvm.polyglot.io.FileSystem;

/**
 * A {@link FileSystem} that refuses every path outside one root, so the spike can answer
 * whether GraalPy honours polyglot IO for a staged-directory read instead of the host's
 * whole filesystem.
 *
 * @author Ivan Rodriguez
 */
final class StagedDirFileSystem implements FileSystem {

	private final Path root;

	StagedDirFileSystem(Path root) {
		this.root = root.toAbsolutePath().normalize();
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
	public void checkAccess(Path path, Set<? extends AccessMode> modes, LinkOption... options) throws IOException {
		gate(path);
		if (Files.notExists(path, options)) {
			throw new NoSuchFileException(path.toString());
		}
		for (AccessMode mode : modes) {
			boolean allowed = switch (mode) {
				case READ -> Files.isReadable(path);
				case WRITE -> Files.isWritable(path);
				case EXECUTE -> Files.isExecutable(path);
			};
			if (!allowed) {
				throw new AccessDeniedException(path.toString() + ":" + mode.name());
			}
		}
	}

	@Override
	public void createDirectory(Path path, FileAttribute<?>... attrs) throws IOException {
		gate(path);
		Files.createDirectory(path, attrs);
	}

	@Override
	public void delete(Path path) throws IOException {
		gate(path);
		Files.delete(path);
	}

	@Override
	public SeekableByteChannel newByteChannel(Path path, Set<? extends java.nio.file.OpenOption> options,
			FileAttribute<?>... attrs) throws IOException {
		gate(path);
		return Files.newByteChannel(path, options, attrs);
	}

	@Override
	public DirectoryStream<Path> newDirectoryStream(Path path, DirectoryStream.Filter<? super Path> filter)
			throws IOException {
		gate(path);
		return Files.newDirectoryStream(path, filter);
	}

	@Override
	public Path toAbsolutePath(Path path) {
		return path.toAbsolutePath().normalize();
	}

	@Override
	public Path toRealPath(Path path, LinkOption... options) throws IOException {
		gate(path);
		return path.toRealPath(options);
	}

	@Override
	public Map<String, Object> readAttributes(Path path, String attributes, LinkOption... options) throws IOException {
		gate(path);
		return Files.readAttributes(path, attributes, options);
	}

	private void gate(Path path) throws IOException {
		if (!path.toAbsolutePath().normalize().startsWith(this.root)) {
			throw new AccessDeniedException(path.toString());
		}
	}

}
