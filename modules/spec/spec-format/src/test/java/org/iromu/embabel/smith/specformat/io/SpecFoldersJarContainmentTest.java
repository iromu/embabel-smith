/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.io.OutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * BH-07 regression: a jar entry whose name carries {@code ..} segments or an absolute
 * path is refused at the extraction boundary, so extraction never writes outside the
 * temporary root made for it.
 *
 * @author Ivan Rodriguez
 */
class SpecFoldersJarContainmentTest {

	private static final String SPEC = "specs/hostile-jar-spec";

	// The file a deep escape lands on beside the system temp directory if extraction
	// ever writes it outside the extraction root.
	private static final String ESCAPED = "smith-spec-containment-probe.yml";

	private final AgentSpecReader reader = new AgentSpecReader();

	// One level up from the extraction root is still outside it, so the whole extraction
	// is refused rather than the entry skipped.
	@Test
	void refusesAJarEntryThatEscapesTheExtractionRoot(@TempDir Path dir) throws Exception {
		Path jar = jarWithExtraEntry(dir.resolve("shallow.jar"), SPEC + "/../sneaky.yml");

		assertThatThrownBy(() -> readWithClassLoaderOver(jar, () -> this.reader.readResource(SPEC)))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining(SPEC);
	}

	// Three levels up lands the entry in the system temp directory itself, the shape the
	// bug hunt's probe reproduced. The refusal is the assertion; the cleanup is for the
	// day the containment regresses and the file appears.
	@Test
	void refusesAJarEntryThatEscapesSeveralLevelsDeep(@TempDir Path dir) throws Exception {
		Path escaped = Path.of(System.getProperty("java.io.tmpdir")).resolve(ESCAPED);
		Path jar = jarWithExtraEntry(dir.resolve("deep.jar"), SPEC + "/../../../" + ESCAPED);

		try {
			assertThatThrownBy(() -> readWithClassLoaderOver(jar, () -> this.reader.readResource(SPEC)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining(SPEC);
			assertThat(Files.exists(escaped)).isFalse();
		}
		finally {
			Files.deleteIfExists(escaped);
		}
	}

	// The control: the same jar without a hostile entry still extracts and reads.
	@Test
	void stillReadsAJarWithNoHostileEntry(@TempDir Path dir) throws Exception {
		Path jar = jarWithExtraEntry(dir.resolve("ordinary.jar"));

		AgentSpec fromJar = readWithClassLoaderOver(jar, () -> this.reader.readResource(SPEC));

		assertThat(fromJar.name()).isEqualTo("hostile-jar-spec");
		assertThat(fromJar.steps()).hasSize(1);
	}

	/**
	 * A jar holding an ordinary spec under {@link #SPEC} plus the given extra entries,
	 * the hostile ones among them named exactly as a hostile archive would name them.
	 * @param jar the jar file to write
	 * @param extraEntries entry names added after the ordinary spec
	 * @return the jar's path
	 */
	private static Path jarWithExtraEntry(Path jar, String... extraEntries) throws Exception {
		try (OutputStream bytes = Files.newOutputStream(jar); JarOutputStream out = new JarOutputStream(bytes)) {
			putEntry(out, SPEC, null);
			putEntry(out, SPEC + "/steps", null);
			putEntry(out, SPEC + "/manifest.yml", """
					name: hostile-jar-spec
					version: 1.0.0
					defaultPlanner: GOAP
					defaultModel: null
					""");
			putEntry(out, SPEC + "/goal.yml", """
					stepType: goal
					name: goalReached
					description: "The goal of the hostile-jar-spec has been reached"
					outputTypeName: Outcome
					export: true
					""");
			putEntry(out, SPEC + "/steps/one.yml", """
					stepType: action
					name: one
					description: "The one step this spec declares"
					inputTypeNames:
					  - UserInput
					outputTypeName: Outcome
					prompt: |
					  Do the thing.
					""");
			for (String extra : extraEntries) {
				out.putNextEntry(new ZipEntry(extra));
				out.write("escaped: true\n".getBytes(StandardCharsets.UTF_8));
				out.closeEntry();
			}
		}
		return jar;
	}

	// One jar entry, as a directory when there is no content to put in it.
	private static void putEntry(JarOutputStream out, String name, String content) throws Exception {
		out.putNextEntry(new ZipEntry((content == null) ? name + "/" : name));
		if (content != null) {
			out.write(content.getBytes(StandardCharsets.UTF_8));
		}
		out.closeEntry();
	}

	/**
	 * Runs a read with a loader that can see nothing but that jar, which is what makes
	 * the jar arm measure the jar rather than the exploded copy still sitting next to it.
	 * @param jar the jar the loader may see
	 * @param read the read to run under it
	 * @return whatever the read returned
	 */
	private static <T> T readWithClassLoaderOver(Path jar, Callable<T> read) throws Exception {
		ClassLoader loader = new URLClassLoader(new URL[] { jar.toUri().toURL() }, null);
		Thread thread = Thread.currentThread();
		ClassLoader previous = thread.getContextClassLoader();
		thread.setContextClassLoader(loader);
		try {
			return read.call();
		}
		finally {
			thread.setContextClassLoader(previous);
			if (loader instanceof AutoCloseable closeable) {
				closeable.close();
			}
		}
	}

}
