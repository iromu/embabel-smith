/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests of the sidecar reader that decides whether a spec is retired. The shape
 * that matters is the fallback: a spec with nothing recorded keeps running, because specs
 * published before stamping existed — and the frozen POC sources — have no sidecar at
 * all.
 */
class LifecycleSidecarTest {

	@TempDir
	Path tmp;

	@Test
	void theDeclaredStateIsReadFromTheSidecar() throws IOException {
		write("state: \"RETIRED\"\n", "retired-spec");

		assertThat(LifecycleSidecar.declaredState(this.tmp.resolve("retired-spec"))).contains("RETIRED");
		assertThat(LifecycleSidecar.retired(this.tmp.resolve("retired-spec"))).isTrue();
	}

	@Test
	void retirementIsMatchedRegardlessOfHowTheWordIsCased() throws IOException {
		write("state: \"retired\"\n", "lowercase-spec");

		assertThat(LifecycleSidecar.retired(this.tmp.resolve("lowercase-spec"))).isTrue();
	}

	@Test
	void anyOtherStateIsRunnable() throws IOException {
		write("state: \"ACTIVE\"\n", "active-spec");
		write("state: \"DEGRADED\"\n", "degraded-spec");

		assertThat(LifecycleSidecar.retired(this.tmp.resolve("active-spec"))).isFalse();
		assertThat(LifecycleSidecar.declaredState(this.tmp.resolve("degraded-spec"))).contains("DEGRADED");
		assertThat(LifecycleSidecar.retired(this.tmp.resolve("degraded-spec"))).isFalse();
	}

	@Test
	void aSpecWithoutASidecarHasNoStateAndStaysRunnable() throws IOException {
		Files.createDirectories(this.tmp.resolve("no-sidecar"));

		assertThat(LifecycleSidecar.declaredState(this.tmp.resolve("no-sidecar"))).isEmpty();
		assertThat(LifecycleSidecar.retired(this.tmp.resolve("no-sidecar"))).isFalse();
	}

	@Test
	void aSidecarThatIsNotReadableIsNoStateAndStaysRunnable() throws IOException {
		// Not a mapping at all, so parsing it fails: an unreadable record must not be
		// read as a retirement.
		write("just a word, not a lifecycle document\n", "corrupt-spec");

		assertThat(LifecycleSidecar.declaredState(this.tmp.resolve("corrupt-spec"))).isEmpty();
		assertThat(LifecycleSidecar.retired(this.tmp.resolve("corrupt-spec"))).isFalse();
	}

	@Test
	void aSidecarRecordingNoStateIsNoState() throws IOException {
		write("contentHash: \"0be2d86f\"\nbaselinePassRate: 1.0\n", "stateless-spec");

		assertThat(LifecycleSidecar.declaredState(this.tmp.resolve("stateless-spec"))).isEmpty();
		assertThat(LifecycleSidecar.retired(this.tmp.resolve("stateless-spec"))).isFalse();
	}

	private void write(String body, String specDir) throws IOException {
		Path dir = this.tmp.resolve(specDir);
		Files.createDirectories(dir);
		Files.writeString(dir.resolve(LifecycleSidecar.FILE_NAME), body);
	}

}
