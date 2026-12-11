/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.control;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.iromu.embabel.smith.builder.improve.LoopPublishPolicy;
import org.iromu.embabel.smith.builder.publish.FolderPublisher;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.publish.Publisher;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LoopNeverPushesTest {

	/**
	 * The studio's Spring configuration, read as bytes rather than loaded: it is the only
	 * class on this classpath that supplies the push flag from configuration, and reading
	 * its constant pool avoids resolving a bean class whose method signatures reference
	 * the web and JPA jars this module excludes.
	 */
	private static final String STUDIO_CONFIG_CLASS = "org/iromu/embabel/smith/studio/config/StudioConfiguration.class";

	private static final String PUSH_SETTING = "embabel-smith.studio.loop.push";

	private static final Path RESOURCES = Path
		.of(System.getProperty("embabel-smith.self-improve.dir", "src/main/resources"));

	private static final Path POC_SOURCES = RESOURCES.resolveSibling("java")
		.resolve("org/iromu/embabel/smith/selfimprove");

	private static final Path CONTROL_TESTS = RESOURCES.getParent()
		.getParent()
		.resolve("test/java/org/iromu/embabel/smith/selfimprove/control");

	/**
	 * Types that carry or act on the push flag. {@code (?<!Loop)Publisher} deliberately
	 * excludes {@code ApprovalQueue.LoopPublisher}, the hook this POC must supply and
	 * which cannot write anything on its own; it matches every publisher that can.
	 */
	private static final List<String> PUBLISHING_REFERENCES = List.of("(?<!Loop)Publisher", "Publishable",
			"PublishResult", "PublishTarget", "LoopPublishPolicy", "LoopPushDisabledException", "ImprovementLoop",
			"LoopService", Pattern.quote(PUSH_SETTING));

	@Test
	void theHeldCandidateGraphReachesNoPublisherAndNoPublishPolicy() {
		HeldForApproval held = new HeldForApproval();
		held.hold(ControlFixtures.candidate("gen1-variant-a"), ControlFixtures.gated("gen1-variant-a", 0.833, 1.0),
				0.333);

		PublishingPathWalk walk = PublishingPathWalk.from(held);

		assertThat(walk.publishingClasses()).isEmpty();
		assertThat(walk.blockedByReflection()).isEmpty();
		// Coverage, not just absence: the walk did enter the queue and read the record it
		// holds, so the empty result above is about a populated graph rather than an
		// empty one.
		assertThat(walk.classes()).contains("org.iromu.embabel.smith.builder.improve.ApprovalQueue",
				"org.iromu.embabel.smith.builder.improve.PendingCandidate",
				"org.iromu.embabel.smith.common.model.AgentSpec");
	}

	@Test
	void theWalkReportsAPublishingPathWhenOneIsPresent() {
		// Control case for the assertion above. A walk that reports nothing because it
		// cannot see what it is looking for is the failure this module has already
		// been caught making once, so the detector is proven against both shapes: a
		// publisher behind a field, and the policy that stores the flag.
		List<String> behindAField = PublishingPathWalk
			.from(new BearingOnAPublisher(new FolderPublisher(PublishTarget.parse("folder:/tmp/unused-poc27"))))
			.publishingClasses();
		assertThat(behindAField).contains(FolderPublisher.class.getName());

		LoopPublishPolicy pushing = new LoopPublishPolicy(true, "git:https://example.invalid/packs.git", null);
		assertThat(PublishingPathWalk.from(pushing).publishingClasses()).contains(LoopPublishPolicy.class.getName());
	}

	@Test
	void thePushFlagHasNoDefaultAndNoWayInButExplicitly() {
		// The flag cannot arrive by omission: the policy is final, has one constructor,
		// its first parameter is the boolean itself, and it declares no factory that
		// could supply a default. So "the loop pushed" is always a line of code that said
		// so.
		Constructor<?>[] constructors = LoopPublishPolicy.class.getDeclaredConstructors();
		assertThat(constructors).hasSize(1);
		assertThat(constructors[0].getParameterTypes()[0]).isEqualTo(boolean.class);
		assertThat(Modifier.isFinal(LoopPublishPolicy.class.getModifiers())).isTrue();
		// JaCoCo injects a synthetic static $jacocoInit() into instrumented classes under
		// the coverage profile; it is an instrumentation artifact, not a factory.
		assertThat(Stream.of(LoopPublishPolicy.class.getDeclaredMethods())
			.filter((method) -> !method.isSynthetic())
			.filter((method) -> Modifier.isStatic(method.getModifiers()))
			.map(Method::getName)
			.toList()).isEmpty();
	}

	@Test
	void theOnlyConfiguredValueOfThePushFlagOnThisClasspathDefaultsToOff() throws IOException {
		String studioConfig = classFileBytes(STUDIO_CONFIG_CLASS);

		assertThat(studioConfig).contains(PUSH_SETTING + ":false");
		assertThat(studioConfig).doesNotContain(PUSH_SETTING + ":true");
	}

	@Test
	void thisModuleNeverConfiguresThePushFlag() throws IOException {
		// The flag is only reachable from outside by setting the key. The POC's own
		// resources never
		// mention it, so there is no run of this module in which it is on.
		List<String> mentions = new ArrayList<>();
		for (Path file : filesUnder(RESOURCES)) {
			String text = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
			if (text.contains(PUSH_SETTING)) {
				mentions.add(file.toString());
			}
		}
		assertThat(mentions).isEmpty();
	}

	@Test
	void noPocProductionSourceNamesAPublishingPath() throws IOException {
		List<Path> sources = javaSourcesUnder(POC_SOURCES);

		// The scan is only worth anything if it read the files it claims to have read,
		// and the path it resolves from is a convention rather than a guarantee.
		assertThat(sources).extracting((path) -> path.getFileName().toString()).contains("HeldForApproval.java");
		assertThat(references(sources)).isEmpty();
	}

	@Test
	void theSourceScanFindsAPublishingReferenceWhenOneIsThere() throws IOException {
		// Control case for the scan: these very tests name a publisher to build the
		// walk's control case, so the same matcher run over them must report it.
		assertThat(references(javaSourcesUnder(CONTROL_TESTS))).isNotEmpty();
	}

	private static List<String> references(List<Path> files) throws IOException {
		List<String> hits = new ArrayList<>();
		for (Path file : files) {
			String code = withoutComments(new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1));
			for (String reference : PUBLISHING_REFERENCES) {
				if (Pattern.compile(reference).matcher(code).find()) {
					hits.add(file.getFileName() + " names " + reference);
				}
			}
		}
		return List.copyOf(hits);
	}

	private static String withoutComments(String text) {
		return text.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\n]*", " ");
	}

	private static List<Path> javaSourcesUnder(Path root) throws IOException {
		try (Stream<Path> paths = filesUnder(root).stream().filter((path) -> path.toString().endsWith(".java"))) {
			return paths.sorted(Comparator.comparing(Path::toString)).toList();
		}
	}

	private static List<Path> filesUnder(Path root) throws IOException {
		if (!Files.isDirectory(root)) {
			throw new IllegalStateException(root + " is not a directory: this test locates the module through the"
					+ " embabel-smith.self-improve.dir convention and cannot check anything if that does not resolve");
		}
		try (Stream<Path> paths = Files.walk(root)) {
			return paths.filter(Files::isRegularFile).sorted(Comparator.comparing(Path::toString)).toList();
		}
	}

	private static String classFileBytes(String resource) throws IOException {
		try (InputStream in = LoopPublishPolicy.class.getClassLoader().getResourceAsStream(resource)) {
			if (in == null) {
				throw new IllegalStateException(resource + " is not on this module's classpath, so the default it"
						+ " supplies cannot be checked here");
			}
			return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
		}
	}

	/**
	 * A field-bearing holder, used only to prove the walk reaches a publisher behind a
	 * field rather than only one it is handed as the root.
	 */
	private record BearingOnAPublisher(Publisher publisher) {
	}

}
