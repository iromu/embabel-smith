/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.common.io;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * Addresses a pack directory that ships on the classpath as a directory {@link Path}.
 *
 * <p>
 * A directory rather than a stream because {@link AgentSpecReader} enumerates
 * {@code steps/} and {@code types/} — the file names are the pack's business, not the
 * reader's. This class reads nothing; {@code AgentSpecReader.read(Path)} stays the only
 * place a pack's bytes are parsed, wherever the pack came from.
 *
 * <p>
 * Exploded classes give a {@code file:} URL that is returned as it stands; a jar gives a
 * {@code jar:} URL, and since no {@code Path} points inside a jar the subtree is written
 * out once to a temporary directory. Extraction is cached per class loader and location,
 * so fifty loads of one pack cost one copy — and a second loader seeing that path in a
 * different jar gets its own copy, not the first's.
 *
 * <p>
 * A native image carries resources as a flat named set with no directory entries, so
 * listing fails there and two disk routes are tried: an explicit override
 * ({@value #OVERRIDE_PROPERTY} / {@value #OVERRIDE_ENV}) and the {@code specs/} folder
 * shipped beside the running program. Classpath wins when it can list, so an override
 * left set in someone's shell cannot replace the compiled-in pack. The case that ordering
 * cannot protect is a classpath that locates the resource but cannot list it — a fallback
 * then answers with a different copy, and that substitution is logged because nothing
 * else about the run would say so. When all three fail, one message names every location
 * tried.
 *
 * @author Ivan Rodriguez
 */
public final class SpecFolders {

	// Read at call time, not bound at startup, so a test can point it at a temporary
	// folder.
	static final String OVERRIDE_PROPERTY = "smith.specs.dir";

	// The only one of the two a native binary accepts: an image does not parse the -D
	// flags a JVM reads.
	static final String OVERRIDE_ENV = "SMITH_SPECS_DIR";

	// JDK logging, not SLF4J: this module's compile classpath holds no logging dependency
	// to borrow it
	// from, the same reason embabel-smith-skillevaluator's scanners use it. Hosts still
	// route it themselves.
	private static final System.Logger LOG = System.getLogger(SpecFolders.class.getName());

	// Keyed by loader because the lookup goes through the context loader: two loaders
	// seeing different jars
	// at the same resource path must not be handed the same copy.
	private static final Map<ClassLoader, Map<String, Path>> EXTRACTED = new ConcurrentHashMap<>();

	private static final Set<Path> EXTRACT_ROOTS = ConcurrentHashMap.newKeySet();

	static {
		// Safe to delete at exit: such a tree only stands in for a pack still in the jar,
		// so nothing writes
		// into it. A hook rather than deleteOnExit because it takes the whole tree,
		// directories included.
		Runtime.getRuntime().addShutdownHook(new Thread(SpecFolders::reclaimExtracted, "smith-spec-extract-cleanup"));
	}

	private SpecFolders() {
	}

	/**
	 * The directory a classpath location occupies, or the directory holding the same pack
	 * when the classpath cannot be listed as one. A fallback that answers after the class
	 * loader had located that location says so with a warning naming both.
	 * @param resourcePath the slash-separated resource path, e.g.
	 * {@code specs/builder-single-spec}
	 * @return a directory on the filesystem holding the resources below
	 * {@code resourcePath}: the class directory itself when the classes are exploded, a
	 * temporary copy when they are inside a jar, and the directory named by the override
	 * or by the running program when neither can be listed
	 * @throws IllegalStateException when no route can list that location, with a message
	 * naming every location that was tried
	 */
	public static Path classpath(String resourcePath) {
		String location = normalize(resourcePath);
		List<String> tried = new ArrayList<>();
		Path fromClasspath = fromClassLoader(location, tried);
		if (fromClasspath != null) {
			return fromClasspath;
		}
		Path fromOverride = fromOverride(location, tried);
		if (fromOverride != null) {
			return substituted(location, fromOverride);
		}
		Path fromProgram = fromRunningProgram(location, tried);
		if (fromProgram != null) {
			return substituted(location, fromProgram);
		}
		throw new IllegalStateException("Cannot list a spec directory at '" + location + "'. Tried "
				+ String.join("; ", tried) + ". Point '" + OVERRIDE_PROPERTY + "' or '" + OVERRIDE_ENV
				+ "' at a directory that holds '" + location + "'.");
	}

	// A named-file-only location answers this way: a `resource:` URL in an image, or a
	// directory the
	// loader names but cannot open.
	private static Path fromClassLoader(String location, List<String> tried) {
		ClassLoader loader = classLoader();
		URL url = loader.getResource(location);
		if (url == null) {
			tried.add("the classpath, which has no directory entry at '" + location
					+ "' (a native image holds resources as a flat named set)");
			return null;
		}
		if ("file".equals(url.getProtocol())) {
			Path dir = fromFileUrl(url);
			if (!Files.isDirectory(dir)) {
				tried.add("the classpath location " + dir + ", which is not a directory");
				return null;
			}
			return dir;
		}
		try {
			return extracted(location, loader);
		}
		catch (UncheckedIOException | IllegalStateException ex) {
			// A named-file-only location answers this way: a `resource:` URL in an image,
			// or a directory the loader names but cannot open.
			tried.add("the classpath location " + url + ", which cannot be listed: " + ex.getMessage());
			return null;
		}
	}

	// The route that works in a native binary.
	private static Path fromOverride(String location, List<String> tried) {
		String named = System.getProperty(OVERRIDE_PROPERTY);
		if (named == null || named.isBlank()) {
			named = System.getenv(OVERRIDE_ENV);
		}
		if (named == null || named.isBlank()) {
			tried.add("no " + OVERRIDE_PROPERTY + " or " + OVERRIDE_ENV + ", which were both unset");
			return null;
		}
		Path dir = Path.of(named).resolve(location);
		if (!Files.isDirectory(dir)) {
			tried.add("the override '" + named + "', which holds no directory " + dir);
			return null;
		}
		return dir;
	}

	// Where the native build ships the pack folder beside the image. Inert on a JVM by
	// construction: there
	// the program is the java binary.
	private static Path fromRunningProgram(String location, List<String> tried) {
		String program = ProcessHandle.current().info().command().orElse(null);
		Path parent = (program != null) ? Path.of(program).getParent() : null;
		Path dir = (parent != null) ? parent.resolve(location) : null;
		if (dir != null && Files.isDirectory(dir)) {
			return dir;
		}
		tried.add((dir != null) ? "the directory beside the running program at " + dir
				: "the running program, whose path this process cannot report");
		return null;
	}

	// The one substitution this class makes unasked: the loader found something, could
	// not list it, and a
	// named directory now answers in its place. Silence here is what let a run read a
	// pack other than the
	// one that shipped. The loader is asked again rather than carrying the answer down,
	// since this is only
	// reached after that route failed.
	private static Path substituted(String location, Path used) {
		URL located = classLoader().getResource(location);
		if (located != null) {
			LOG.log(System.Logger.Level.WARNING, "The class loader located " + located + " but could not list it"
					+ " as a directory, so this run reads the pack from " + used + " instead.");
		}
		return used;
	}

	// Cached so fifty loads of one pack pay one copy, and a second loader seeing a
	// different jar under the
	// same resource path is not handed the first loader's copy.
	private static Path extracted(String location, ClassLoader loader) {
		return EXTRACTED.computeIfAbsent(loader, (key) -> new ConcurrentHashMap<>())
			.computeIfAbsent(location, (key) -> {
				try {
					return extract(key, loader);
				}
				catch (IOException ex) {
					throw new UncheckedIOException(
							"Cannot materialize the spec directory '" + key + "': " + ex.getMessage(), ex);
				}
			});
	}

	private static Path extract(String location, ClassLoader loader) throws IOException {
		URL url = loader.getResource(location);
		if (url == null) {
			throw new IOException("The classpath location '" + location + "' disappeared between lookup and listing");
		}
		if (!"jar".equals(url.getProtocol())) {
			throw new IOException("The classpath location '" + location + "' is a " + url.getProtocol()
					+ " URL, and only file: and jar: locations can be listed as directories");
		}
		if (!(url.openConnection() instanceof JarURLConnection connection)) {
			throw new IOException("The jar URL for '" + location + "' is not a " + JarURLConnection.class.getName()
					+ ", so its entries cannot be listed");
		}
		connection.setUseCaches(false);
		String prefix = prefixOf(connection.getEntryName());
		Path temp = Files.createTempDirectory("smith-spec-");
		EXTRACT_ROOTS.add(temp);
		Path root = temp.resolve(location);
		Files.createDirectories(root);
		try (JarFile jar = connection.getJarFile()) {
			for (JarEntry entry : Collections.list(jar.entries())) {
				String name = entry.getName();
				if (entry.isDirectory() || !name.startsWith(prefix)) {
					continue;
				}
				Path target = root.resolve(name.substring(prefix.length()));
				Files.createDirectories(target.getParent());
				try (InputStream content = jar.getInputStream(entry)) {
					Files.copy(content, target);
				}
			}
		}
		return root;
	}

	// What the shutdown hook runs. Safe because such a tree only stands in for a pack
	// still in the jar, so
	// a run that ends leaves nothing behind anyone still needed.
	private static void reclaimExtracted() {
		for (Path root : EXTRACT_ROOTS) {
			deleteTree(root);
		}
	}

	// Best effort: a file the OS will not hand back is a disk leak at exit, not a wrong
	// answer, and there is
	// nobody left to tell.
	private static void deleteTree(Path root) {
		if (!Files.exists(root)) {
			return;
		}
		try (Stream<Path> paths = Files.walk(root)) {
			paths.sorted(Comparator.reverseOrder()).forEach((path) -> {
				try {
					Files.delete(path);
				}
				catch (IOException ignored) {
					// best-effort cleanup; ignore failures
				}
			});
		}
		catch (IOException ignored) {
			// best-effort cleanup; ignore failures
		}
	}

	private static String prefixOf(String entryName) {
		String trimmed = entryName.endsWith("/") ? entryName.substring(0, entryName.length() - 1) : entryName;
		return trimmed + "/";
	}

	private static Path fromFileUrl(URL url) {
		try {
			return Path.of(url.toURI());
		}
		catch (Exception ex) {
			throw new IllegalStateException("Cannot turn the classpath URL " + url + " into a directory", ex);
		}
	}

	private static String normalize(String resourcePath) {
		String location = resourcePath.startsWith("/") ? resourcePath.substring(1) : resourcePath;
		return location.endsWith("/") ? location.substring(0, location.length() - 1) : location;
	}

	private static ClassLoader classLoader() {
		ClassLoader context = Thread.currentThread().getContextClassLoader();
		return (context != null) ? context : SpecFolders.class.getClassLoader();
	}

}
