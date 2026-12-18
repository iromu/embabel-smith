/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.core.ToolGroup;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The mapping from a pack's declaration to the groups a boot registers: one group per
 * declared role, in declaration order, with the defaults a declaration may leave out. The
 * boot-level contract — the declared roles joining the resolver's — is pinned by
 * {@code ResolvedToolGroupsIT}.
 */
class PackToolGroupsAutoConfigurationTest {

	@Test
	void declaresOneGroupPerRoleInDeclarationOrder(@TempDir Path pack) throws IOException {
		Files.writeString(pack.resolve("tool-groups.yml"), """
				includes:
				  search-tools:
				    description: "Web search for the pack's steps"
				    provider: "brave"
				    tools:
				      - search_web
				      - fetch_page
				  math-tools:
				    tools:
				      - calculate
				""");

		List<ToolGroup> groups = PackToolGroupsAutoConfiguration.declared(spec(pack), List.of());

		assertThat(groups).hasSize(2);
		assertThat(groups.get(0).getMetadata().getRole()).isEqualTo("search-tools");
		assertThat(groups.get(0).getMetadata().getProvider()).isEqualTo("brave");
		assertThat(groups.get(0).getMetadata().getDescription()).isEqualTo("Web search for the pack's steps");
		assertThat(groups.get(1).getMetadata().getRole()).isEqualTo("math-tools");
	}

	@Test
	void aDeclarationThatLeavesOutProviderAndDescriptionTakesTheDefaults(@TempDir Path pack) throws IOException {
		Files.writeString(pack.resolve("tool-groups.yml"), """
				includes:
				  search-tools:
				    tools:
				      - search_web
				""");

		List<ToolGroup> groups = PackToolGroupsAutoConfiguration.declared(spec(pack), List.of());

		assertThat(groups).hasSize(1);
		assertThat(groups.get(0).getMetadata().getProvider()).isEqualTo("embabel");
		assertThat(groups.get(0).getMetadata().getDescription()).isEqualTo("search-tools");
	}

	@Test
	void aPackWithoutTheFileDeclaresNothing(@TempDir Path pack) {
		assertThat(PackToolGroupsAutoConfiguration.declared(spec(pack), List.of())).isEmpty();
	}

	private static ResolvedSpec spec(Path pack) {
		return new ResolvedSpec(pack, "declaring-pack", "hash", true);
	}

}
