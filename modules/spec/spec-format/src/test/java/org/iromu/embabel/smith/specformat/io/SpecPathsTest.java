/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SpecPathsTest {

	@Test
	void resolvesAPlainNameUnderTheDirectory() {
		assertThat(SpecPaths.resolveUnder(Path.of("/base"), "agent")).isEqualTo(Path.of("/base/agent"));
	}

	@Test
	void refusesANameThatWouldEscapeTheDirectory() {
		assertThatThrownBy(() -> SpecPaths.resolveUnder(Path.of("/base"), "../../evil"))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("../../evil");
	}

	@Test
	void refusesAnAbsoluteName() {
		assertThatThrownBy(() -> SpecPaths.resolveUnder(Path.of("/base"), "/etc/passwd"))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void refusesANameThatNamesTheDirectoryItself() {
		assertThatThrownBy(() -> SpecPaths.resolveUnder(Path.of("/base"), ""))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> SpecPaths.resolveUnder(Path.of("/base"), "."))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theSingleSegmentRule() {
		assertThat(SpecPaths.isSingleSegment("agent")).isTrue();
		assertThat(SpecPaths.isSingleSegment("my.agent-1")).isTrue();
		assertThat(SpecPaths.isSingleSegment("a/b")).isFalse();
		assertThat(SpecPaths.isSingleSegment("a\\b")).isFalse();
		assertThat(SpecPaths.isSingleSegment(".")).isFalse();
		assertThat(SpecPaths.isSingleSegment("..")).isFalse();
		assertThat(SpecPaths.isSingleSegment(null)).isFalse();
	}

}
