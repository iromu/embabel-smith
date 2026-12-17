/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.source;

import java.nio.file.Path;

import org.iromu.embabel.smith.specsource.FolderSpecSource;
import org.iromu.embabel.smith.specsource.GitSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/**
 * Offline tests pinning the studio's source-URI copy of the grammar to
 * {@code SpecSource.parse}'s: {@code file:} (with {@code folder:} as alias), and
 * {@code git:<url>#<ref>} with the ref in the URI fragment.
 */
class SourcesTest {

	private final Path cacheRoot = Path.of("/tmp/studio-source-cache");

	@Test
	void parsesFileAndFolderSchemesToAFolderSource() {
		assertThat(Sources.parse("file:/a", cacheRoot)).isInstanceOf(FolderSpecSource.class);
		assertThat(Sources.parse("folder:/a", cacheRoot)).isInstanceOf(FolderSpecSource.class);
	}

	@Test
	void parsesGitFragmentAsRefKeepingUserinfoInTheUrl() {
		SpecSource source = Sources.parse("git:https://user@host.example.com/repo.git#main", cacheRoot);

		GitSpecSource git = (GitSpecSource) source;
		assertThat(git.url()).isEqualTo("https://user@host.example.com/repo.git");
		assertThat(git.ref()).isEqualTo("main");
	}

	@Test
	void parsesGitWithoutFragmentToNoRef() {
		GitSpecSource git = (GitSpecSource) Sources.parse("git:https://example.com/repo.git", cacheRoot);
		assertThat(git.ref()).isNull();
	}

	@Test
	void rejectsUnknownScheme() {
		assertThatIllegalArgumentException().isThrownBy(() -> Sources.parse("svn:https://example.com/repo", cacheRoot))
			.withMessageContaining("svn");
	}

}
