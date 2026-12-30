/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.specdiagram;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The README section replaces the diagram and nothing else.
 *
 * @author Ivan Rodriguez
 */
class SpecDiagramReadmeTest {

	@TempDir
	Path tmp;

	@Test
	void aDirectoryWithNoReadmeGainsTheOneTheBuilderWrites() throws Exception {
		SpecDiagramReadme.refreshOrCreate(this.tmp, "auto-ontology", "flowchart LR\n    a(\"a\")");

		String readme = Files.readString(this.tmp.resolve("README.md"));
		assertThat(readme).startsWith("# The auto-ontology specification\n");
		assertThat(readme).contains(SpecDiagramReadme.START).contains(SpecDiagramReadme.END);
		assertThat(readme).contains("flowchart LR");
	}

	@Test
	void aRefreshReplacesTheDiagramAndKeepsTheProse() throws Exception {
		Path readme = this.tmp.resolve("README.md");
		Files.writeString(readme, "# Title\n\nHand-written prose.\n\n"
				+ SpecDiagramReadme.section("flowchart LR\n    old(\"old\")") + "\n\nMore prose.\n");

		SpecDiagramReadme.refreshOrCreate(this.tmp, "auto-ontology", "flowchart LR\n    fresh(\"fresh\")");

		String text = Files.readString(readme);
		assertThat(text).contains("Hand-written prose.").contains("More prose.");
		assertThat(text).contains("fresh(\"fresh\")").doesNotContain("old(\"old\")");
		assertThat(text.indexOf(SpecDiagramReadme.START)).as("the markers keep their order and sit where they sat")
			.isLessThan(text.indexOf(SpecDiagramReadme.END));
	}

	@Test
	void aReadmeWithoutMarkersGainsTheSectionAtTheEnd() throws Exception {
		Path readme = this.tmp.resolve("README.md");
		Files.writeString(readme, "# Title\n\nProse only.\n");

		SpecDiagramReadme.refreshOrCreate(this.tmp, "auto-ontology", "flowchart LR\n    a(\"a\")");

		String text = Files.readString(readme);
		assertThat(text).startsWith("# Title\n");
		assertThat(text).contains("Prose only.").contains(SpecDiagramReadme.START);
	}

}
