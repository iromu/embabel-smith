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
import java.util.stream.Stream;
import java.util.zip.ZipEntry;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClasspathSpecReadTest {

	private static final String SPEC = "specs/acme-explainer";

	private final AgentSpecReader reader = new AgentSpecReader();

	@Test
	void readsASpecFromExplodedClassesOnTheClasspath() throws Exception {
		AgentSpec spec = this.reader.readResource(SPEC);

		assertThat(spec.name()).isEqualTo("acme-explainer");
		assertThat(spec.steps().stream().map(step -> step.name())).containsExactly("extractTopic", "writeExplainer");
		assertThat(spec.types().stream().map(type -> type.name())).containsExactly("ExplainerText", "TopicBrief");
		assertThat(spec.goalOutputType()).isEqualTo("ExplainerText");
	}

	@Test
	void readsTheSameSpecFromInsideAJarWhereThereIsNoDirectoryToRead(@TempDir Path dir) throws Exception {
		AgentSpec exploded = this.reader.readResource(SPEC);
		Path jar = jarOfExplodedSpec(dir);

		AgentSpec fromJar = readWithClassLoaderOver(jar, () -> this.reader.readResource(SPEC));

		assertThat(fromJar).isEqualTo(exploded);
	}

	@Test
	void refusesToInventWhereASpecOnTheClasspathIs() {
		assertThatThrownBy(() -> this.reader.readResource("specs/no-such-spec"))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("specs/no-such-spec");
	}

	/**
	 * The extraction cache is keyed by the class loader as well as by the resource path,
	 * which is the half a single jar cannot show. The lookup goes through the context
	 * loader, so a second loader that answers for the same path out of a different jar
	 * has to be given its own copy; an entry keyed by path alone hands it the first
	 * loader's extraction, and reading one jar while asked for another is not a failure
	 * anything here would report.
	 */
	@Test
	void readsTheJarItsOwnLoaderAnswersFromWhenTwoJarsShareThePath(@TempDir Path dir) throws Exception {
		Path first = jarWithStep(dir.resolve("first.jar"), "stepFromFirstJar");
		Path second = jarWithStep(dir.resolve("second.jar"), "stepFromSecondJar");

		AgentSpec fromFirst = readWithClassLoaderOver(first, () -> this.reader.readResource(SPEC));
		AgentSpec fromSecond = readWithClassLoaderOver(second, () -> this.reader.readResource(SPEC));

		assertThat(fromFirst.steps().stream().map(step -> step.name())).containsExactly("stepFromFirstJar");
		assertThat(fromSecond.steps().stream().map(step -> step.name())).containsExactly("stepFromSecondJar");
	}

	/**
	 * A jar holding the same spec path twice over, in content only: the manifest, goal
	 * and single step are the shape the fixture on disk has, and the step is the one
	 * thing that says which jar the bytes came from. Directory entries are written as an
	 * archiver writes them, because a loader only answers for a directory it can see as
	 * one.
	 */
	private static Path jarWithStep(Path jar, String stepName) throws Exception {
		try (OutputStream bytes = Files.newOutputStream(jar); JarOutputStream out = new JarOutputStream(bytes)) {
			putEntry(out, SPEC, null);
			putEntry(out, SPEC + "/steps", null);
			putEntry(out, SPEC + "/manifest.yml", """
					name: acme-explainer
					version: 1.0.0
					defaultPlanner: GOAP
					defaultModel: null
					""");
			putEntry(out, SPEC + "/goal.yml", """
					stepType: goal
					name: goalReached
					description: "The goal of the acme-explainer spec has been reached"
					outputTypeName: Outcome
					export: true
					""");
			putEntry(out, SPEC + "/steps/" + stepName + ".yml", """
					stepType: action
					name: %s
					description: "The one step this spec declares"
					inputTypeNames:
					  - UserInput
					outputTypeName: Outcome
					prompt: |
					  Do the thing.
					""".formatted(stepName));
		}
		return jar;
	}

	/**
	 * One jar entry, as a directory when there is no content to put in it.
	 */
	private static void putEntry(JarOutputStream out, String name, String content) throws Exception {
		out.putNextEntry(new ZipEntry((content == null) ? name + "/" : name));
		if (content != null) {
			out.write(content.getBytes(StandardCharsets.UTF_8));
		}
		out.closeEntry();
	}

	/**
	 * The fixture spec as a jar, with the same resource paths it has on disk, and
	 * directory entries included the way an archiver writes them.
	 */
	private static Path jarOfExplodedSpec(Path dir) throws Exception {
		Path exploded = SpecFolders.classpath(SPEC);
		Path jar = dir.resolve("spec.jar");
		try (OutputStream bytes = Files.newOutputStream(jar); JarOutputStream out = new JarOutputStream(bytes)) {
			try (Stream<Path> files = Files.walk(exploded)) {
				for (Path file : files.sorted().toList()) {
					String relative = exploded.relativize(file).toString().replace('\\', '/');
					String entry = relative.isEmpty() ? SPEC : SPEC + "/" + relative;
					out.putNextEntry(new ZipEntry(Files.isDirectory(file) ? entry + "/" : entry));
					if (Files.isRegularFile(file)) {
						Files.copy(file, out);
					}
					out.closeEntry();
				}
			}
		}
		return jar;
	}

	/**
	 * Runs a read with a loader that can see nothing but that jar, which is what makes
	 * the jar arm measure the jar rather than the exploded copy still sitting next to it.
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
