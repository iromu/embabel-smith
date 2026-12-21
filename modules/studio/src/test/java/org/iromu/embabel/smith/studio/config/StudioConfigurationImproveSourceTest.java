/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.iromu.embabel.smith.builder.improve.BuilderPackSurface;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class StudioConfigurationImproveSourceTest {

	private static final Path SOURCE_PACKS = Path.of("modules", "builder", "builder-common", "src", "main", "resources",
			"specs");

	private final AgentSpecWriter writer = new AgentSpecWriter();

	@Test
	void withNoConfigurationTheLoopWatchesTheBuilderSourcePacks() throws Exception {
		SpecSource source = new StudioConfiguration().improveSource("",
				new EmbabelSmithProperties(null, null, null, null, null), "");

		String root = source.resolve().origin().root().toString().replace(java.io.File.separatorChar, '/');
		assertThat(root).as("the default surface is the builder's pack sources, named by path")
			.endsWith(SOURCE_PACKS.toString());
		assertThat(root).as("and never the built copy a build would silently recopy").doesNotContain("target/classes");
		// A directory with the right name but nothing in it would satisfy the path
		// assertions, so read a pack through the source the bean actually returned.
		var resolved = source.resolve();
		assertThat(resolved.packs()).as("the shipped packs are readable through it").isNotEmpty();
		assertThat(resolved.packs()).allSatisfy(pack -> assertThat(pack.root()).startsWith(resolved.origin().root()));
	}

	@Test
	void theDefaultSurfaceIsTheOneTheBuilderMutatesInPlace() throws Exception {
		SpecSource source = new StudioConfiguration().improveSource("",
				new EmbabelSmithProperties(null, null, null, null, null), "");

		assertThat(source.resolve().origin().root()).isEqualTo(BuilderPackSurface.root());
	}

	@Test
	void anExplicitImproveSourceStillWinsOverTheDefault(@TempDir Path library) throws Exception {
		this.writer.write(SampleAgentSpecs.explainer(), library.resolve(SampleAgentSpecs.explainer().name()));
		Path otherSource = Files.createTempDirectory("embabel-smith-studio-other-source-");

		SpecSource source = new StudioConfiguration().improveSource("folder:" + library,
				new EmbabelSmithProperties(List.of("folder:" + otherSource), null, null, null, null), "");

		assertThat(source.resolve().origin().root()).isEqualTo(library);
		assertThat(source.resolve().packs()).extracting(ResolvedSpec::name)
			.containsExactly(SampleAgentSpecs.explainer().name());
	}

	@Test
	void theConfiguredSourceWinsWhenNoImproveSourceIsSet(@TempDir Path library) throws Exception {
		this.writer.write(SampleAgentSpecs.explainer(), library.resolve(SampleAgentSpecs.explainer().name()));

		SpecSource source = new StudioConfiguration().improveSource("",
				new EmbabelSmithProperties(List.of("folder:" + library), null, null, null, null), "");

		assertThat(source.resolve().origin().root()).isEqualTo(library);
	}

}
