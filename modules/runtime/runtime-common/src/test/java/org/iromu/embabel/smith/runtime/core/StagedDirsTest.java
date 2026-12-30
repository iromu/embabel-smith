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

class StagedDirsTest {

	@TempDir
	Path tmp;

	@Test
	void theSweepDeletesEveryTrackedDirectory() throws IOException {
		Path staged = Files.createDirectories(this.tmp.resolve("staged/steps"));
		Files.writeString(staged.resolve("goal.yml"), "goal: the one\n");

		StagedDirs.track(staged);
		StagedDirs.sweep();

		assertThat(staged).doesNotExist();
	}

}
