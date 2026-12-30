/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.publish;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// BH-09: replacement stages the new tree before anything destructive happens, so a writer
// that fails partway leaves the previous artifact intact; any existing path at the unit
// name — directory or stray file — is a collision unless overwrite is explicit.
class FolderPublisherReplaceSafetyTest {

	@Test
	void aFailedWriterLeavesThePreviousArtifactIntact(@TempDir Path library) throws Exception {
		FolderPublisher publisher = new FolderPublisher(PublishTarget.parse("folder:" + library));
		publisher.publish(new StubSpec("keep-me"), false, false);

		assertThatThrownBy(() -> publisher.publish(new FailingSpec("keep-me"), true, false))
			.isInstanceOf(IOException.class)
			.hasMessageContaining("writer failed after writing");

		// The old tree stands, with only its own files...
		assertThat(library.resolve("keep-me").resolve("manifest.yml")).isRegularFile();
		assertThat(Files.readString(library.resolve("keep-me").resolve("manifest.yml"))).contains("name: keep-me");
		// ...no partial file from the failed writer...
		assertThat(library.resolve("keep-me").resolve("partial.txt")).doesNotExist();
		// ...and no staging or backup siblings left behind.
		try (var entries = Files.list(library)) {
			assertThat(entries.map((path) -> path.getFileName().toString()).toList()).containsExactly("keep-me");
		}
	}

	@Test
	void aRegularFileAtTheUnitPathIsACollisionUnlessOverwrite(@TempDir Path library) throws Exception {
		Files.writeString(library.resolve("explainer"), "a stray regular file");
		FolderPublisher publisher = new FolderPublisher(PublishTarget.parse("folder:" + library));

		assertThatThrownBy(() -> publisher.publish(new StubSpec("explainer"), false, false))
			.isInstanceOf(CollisionException.class)
			.hasMessageContaining("explainer");

		// The refusal touched nothing.
		assertThat(library.resolve("explainer")).isRegularFile();
		assertThat(Files.readString(library.resolve("explainer"))).isEqualTo("a stray regular file");

		PublishResult replaced = publisher.publish(new StubSpec("explainer"), true, false);

		assertThat(replaced.location()).isEqualTo(library.resolve("explainer").toString());
		assertThat(library.resolve("explainer")).isDirectory();
		assertThat(library.resolve("explainer").resolve("manifest.yml")).isRegularFile();
	}

	private record StubSpec(String name) implements Publishable {

		@Override
		public double baselinePassRate() {
			return 1.0;
		}

		@Override
		public void writeTo(Path directory) throws IOException {
			Files.writeString(directory.resolve("manifest.yml"), "name: " + name() + "\n");
		}

	}

	private record FailingSpec(String name) implements Publishable {

		@Override
		public double baselinePassRate() {
			return 0.5;
		}

		@Override
		public void writeTo(Path directory) throws IOException {
			Files.writeString(directory.resolve("partial.txt"), "half-written");
			throw new IOException("writer failed after writing");
		}

	}

}
