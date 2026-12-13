/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specsource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class PackContentHasherTest {

	@TempDir
	Path temp;

	private final AgentSpecWriter writer = new AgentSpecWriter();

	@Test
	void hashIsStableForIdenticalContent() throws IOException {
		Path packA = writer.write(SampleAgentSpecs.explainer(), temp.resolve("a"));
		Path packB = writer.write(SampleAgentSpecs.explainer(), temp.resolve("b"));

		assertThat(PackContentHasher.hash(packA)).isEqualTo(PackContentHasher.hash(packA))
			.isEqualTo(PackContentHasher.hash(packB));
	}

	@Test
	void hashChangesWhenAStepFileIsEdited() throws IOException {
		Path pack = writer.write(SampleAgentSpecs.explainer(), temp.resolve("pack"));
		String before = PackContentHasher.hash(pack);

		Files.writeString(pack.resolve("steps").resolve("extractTopic.yml"),
				"# edited\n" + Files.readString(pack.resolve("steps").resolve("extractTopic.yml")));

		assertThat(PackContentHasher.hash(pack)).isNotEqualTo(before);
	}

	@Test
	void hashChangesWhenTheManifestOrGoalIsEdited() throws IOException {
		Path pack = writer.write(SampleAgentSpecs.explainer(), temp.resolve("pack"));
		String before = PackContentHasher.hash(pack);

		Files.writeString(pack.resolve("goal.yml"), Files.readString(pack.resolve("goal.yml")) + "\n# edited");

		assertThat(PackContentHasher.hash(pack)).isNotEqualTo(before);
	}

	@Test
	void hashChangesWhenTheReferencesFileIsEdited() throws IOException {
		Path pack = writer.write(SampleAgentSpecs.explainer(), temp.resolve("pack"));
		String before = PackContentHasher.hash(pack);

		Files.writeString(pack.resolve("references.yml"),
				"references:\n  - name: guide\n    kind: directory\n    path: references\n");
		String declared = PackContentHasher.hash(pack);
		assertThat(declared).as("a pack that grows a references.yml is not the pack it was").isNotEqualTo(before);

		Files.writeString(pack.resolve("references.yml"),
				"references:\n  - name: guide\n    kind: directory\n    path: references/archive\n");

		assertThat(PackContentHasher.hash(pack)).as("an edit inside the file moves it too, as nothing else can")
			.isNotEqualTo(declared);
	}

	@Test
	void hashChangesWhenThePresentationFileIsAddedEditedAndRemoved() throws IOException {
		Path pack = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("pack"));
		String before = PackContentHasher.hash(pack);

		Files.writeString(pack.resolve("a2ui.yml"), "flow: detail\n");
		String declared = PackContentHasher.hash(pack);
		assertThat(declared).as("a pack that grows an a2ui.yml is not the pack it was").isNotEqualTo(before);

		Files.writeString(pack.resolve("a2ui.yml"), "flow: list\n");
		assertThat(PackContentHasher.hash(pack)).as("an edit inside the file moves it too").isNotEqualTo(declared);

		Files.delete(pack.resolve("a2ui.yml"));
		assertThat(PackContentHasher.hash(pack)).as("losing the declaration returns the pack to what it was")
			.isEqualTo(before);
	}

	@Test
	void hashIgnoresNonFormatFiles() throws IOException {
		Path pack = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("pack"));
		String before = PackContentHasher.hash(pack);

		Files.writeString(pack.resolve("README.md"), "notes about the pack");
		Files.writeString(pack.resolve("steps").resolve("scratch.txt"), "not a step");
		Files.writeString(pack.resolve("types").resolve(".gitkeep"), "changed");

		assertThat(PackContentHasher.hash(pack)).isEqualTo(before);
	}

}
