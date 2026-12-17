/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specsource;

import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class SpecSourceParseTest {

	@Test
	@DisplayName("file URI parses to a FolderSpecSource rooted at the path")
	void fileUriParses() {
		SpecSource source = SpecSource.parse("file:./agent-specs");

		assertThat(source).isInstanceOf(FolderSpecSource.class);
		assertThat(((FolderSpecSource) source).root()).isEqualTo(Path.of("./agent-specs"));
	}

	@Test
	@DisplayName("folder URI is accepted as an alias of file")
	void folderUriIsAnAliasOfFile() {
		SpecSource source = SpecSource.parse("folder:./agent-specs");

		assertThat(source).isInstanceOf(FolderSpecSource.class);
		assertThat(((FolderSpecSource) source).root()).isEqualTo(Path.of("./agent-specs"));
	}

	@Test
	@DisplayName("absolute folder URI parses")
	void absoluteFolderUriParses() {
		SpecSource source = SpecSource.parse("folder:/tmp/packs");

		assertThat(source).isInstanceOf(FolderSpecSource.class);
		assertThat(((FolderSpecSource) source).root()).isEqualTo(Path.of("/tmp/packs"));
	}

	@Test
	@DisplayName("git URI with a ref parses to a pinned GitSpecSource")
	void gitUriWithRefParses() {
		SpecSource source = SpecSource.parse("git:https://example.com/org/specs.git#v1.2");

		GitSpecSource git = (GitSpecSource) source;
		assertThat(git.url()).isEqualTo("https://example.com/org/specs.git");
		assertThat(git.ref()).isEqualTo("v1.2");
	}

	@Test
	@DisplayName("git URI without a ref defaults to the repository default branch")
	void gitUriWithoutRefParsesToDefaultRef() {
		SpecSource source = SpecSource.parse("git:https://example.com/org/specs.git");

		GitSpecSource git = (GitSpecSource) source;
		assertThat(git.url()).isEqualTo("https://example.com/org/specs.git");
		assertThat(git.ref()).isNull();
	}

	@Test
	@DisplayName("git URI with userinfo keeps it intact and pins the fragment as the ref")
	void gitUriWithUserinfoAndFragmentParses() {
		SpecSource source = SpecSource.parse("git:https://user@host.example.com/org/specs.git#main");

		GitSpecSource git = (GitSpecSource) source;
		assertThat(git.url()).isEqualTo("https://user@host.example.com/org/specs.git");
		assertThat(git.ref()).isEqualTo("main");
	}

	@Test
	@DisplayName("scp-style git URI with a fragment parses")
	void scpStyleGitUriWithFragmentParses() {
		SpecSource source = SpecSource.parse("git:git@github.com:org/repo.git#feature-branch");

		GitSpecSource git = (GitSpecSource) source;
		assertThat(git.url()).isEqualTo("git@github.com:org/repo.git");
		assertThat(git.ref()).isEqualTo("feature-branch");
	}

	@Test
	@DisplayName("local-path git URI parses")
	void localPathGitUriParses() {
		SpecSource source = SpecSource.parse("git:/tmp/specs-repo.git#deadbeef");

		GitSpecSource git = (GitSpecSource) source;
		assertThat(git.url()).isEqualTo("/tmp/specs-repo.git");
		assertThat(git.ref()).isEqualTo("deadbeef");
	}

	@Test
	@DisplayName("unknown scheme is rejected with an error naming the URI")
	void unknownSchemeIsRejected() {
		assertThatIllegalArgumentException().isThrownBy(() -> SpecSource.parse("svn:https://example.com/repo"))
			.withMessageContaining("svn:https://example.com/repo")
			.withMessageContaining("svn");
	}

	@Test
	@DisplayName("empty URI is rejected")
	void emptyUriIsRejected() {
		assertThatIllegalArgumentException().isThrownBy(() -> SpecSource.parse("")).withMessageContaining("empty");
		assertThatIllegalArgumentException().isThrownBy(() -> SpecSource.parse("   "));
	}

	@Test
	@DisplayName("URI without a scheme is rejected")
	void schemelessUriIsRejected() {
		assertThatIllegalArgumentException().isThrownBy(() -> SpecSource.parse("agent-specs"))
			.withMessageContaining("agent-specs");
	}

	@Test
	@DisplayName("scheme with an empty path is rejected")
	void emptyPathIsRejected() {
		assertThatIllegalArgumentException().isThrownBy(() -> SpecSource.parse("folder:"))
			.withMessageContaining("folder:");
		assertThatIllegalArgumentException().isThrownBy(() -> SpecSource.parse("git:"));
	}

	@Test
	@DisplayName("git URI with an empty ref after @ is rejected")
	void gitUriWithEmptyRefIsRejected() {
		assertThatIllegalArgumentException().isThrownBy(() -> SpecSource.parse("git:/tmp/repo.git#"))
			.withMessageContaining("git:/tmp/repo.git#");
	}

	@Test
	@DisplayName("URI starting with the colon is rejected as having no scheme")
	void uriStartingWithTheColonIsRejectedAsSchemeless() {
		assertThatIllegalArgumentException().isThrownBy(() -> SpecSource.parse(":specs"))
			.withMessageContaining("no scheme");
	}

	@Test
	@DisplayName("git URI with nothing before the fragment is rejected as malformed")
	void gitUriWithNothingBeforeTheFragmentIsRejectedAsMalformed() {
		assertThatIllegalArgumentException().isThrownBy(() -> SpecSource.parse("git:#main"))
			.withMessageContaining("malformed");
	}

}
