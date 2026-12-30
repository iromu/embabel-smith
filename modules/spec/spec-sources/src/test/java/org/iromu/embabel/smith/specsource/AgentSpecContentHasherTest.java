/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specsource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecContentHasherTest {

	@TempDir
	Path temp;

	private final AgentSpecWriter writer = new AgentSpecWriter();

	@Test
	void hashIsStableForIdenticalContent() throws IOException {
		Path specA = writer.write(SampleAgentSpecs.explainer(), temp.resolve("a"));
		Path specB = writer.write(SampleAgentSpecs.explainer(), temp.resolve("b"));

		assertThat(AgentSpecContentHasher.hash(specA)).isEqualTo(AgentSpecContentHasher.hash(specA))
			.isEqualTo(AgentSpecContentHasher.hash(specB));
	}

	@Test
	void hashChangesWhenAStepFileIsEdited() throws IOException {
		Path spec = writer.write(SampleAgentSpecs.explainer(), temp.resolve("spec"));
		String before = AgentSpecContentHasher.hash(spec);

		Files.writeString(spec.resolve("steps").resolve("extractTopic.yml"),
				"# edited\n" + Files.readString(spec.resolve("steps").resolve("extractTopic.yml")));

		assertThat(AgentSpecContentHasher.hash(spec)).isNotEqualTo(before);
	}

	@Test
	void hashChangesWhenTheManifestOrGoalIsEdited() throws IOException {
		Path spec = writer.write(SampleAgentSpecs.explainer(), temp.resolve("spec"));
		String before = AgentSpecContentHasher.hash(spec);

		Files.writeString(spec.resolve("goal.yml"), Files.readString(spec.resolve("goal.yml")) + "\n# edited");

		assertThat(AgentSpecContentHasher.hash(spec)).isNotEqualTo(before);
	}

	@Test
	void aReferenceDeclarationIsHashedWithItsStepWhileTheMaterialItPointsAtStaysOutOfTheHash() throws IOException {
		Path spec = writer.write(SampleAgentSpecs.explainer(), temp.resolve("spec"));
		String before = AgentSpecContentHasher.hash(spec);

		Path step = spec.resolve("steps").resolve("extractTopic.yml");
		Files.writeString(step, Files.readString(step) + "references:\n  - name: guide\n    kind: directory\n"
				+ "    path: references\n");
		String declared = AgentSpecContentHasher.hash(spec);
		assertThat(declared).as("a declaration is hashed with the step that carries it").isNotEqualTo(before);

		Files.createDirectories(spec.resolve("references"));
		Files.writeString(spec.resolve("references/guide.md"), "The domain, carried by the spec.\n");

		assertThat(AgentSpecContentHasher.hash(spec)).as("the material a declaration points at is not spec surface")
			.isEqualTo(declared);
	}

	@Test
	void hashChangesWhenThePresentationFileIsAddedEditedAndRemoved() throws IOException {
		Path spec = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("spec"));
		String before = AgentSpecContentHasher.hash(spec);

		Files.writeString(spec.resolve("a2ui.yml"), "flow: detail\n");
		String declared = AgentSpecContentHasher.hash(spec);
		assertThat(declared).as("a spec that grows an a2ui.yml is not the spec it was").isNotEqualTo(before);

		Files.writeString(spec.resolve("a2ui.yml"), "flow: list\n");
		assertThat(AgentSpecContentHasher.hash(spec)).as("an edit inside the file moves it too").isNotEqualTo(declared);

		Files.delete(spec.resolve("a2ui.yml"));
		assertThat(AgentSpecContentHasher.hash(spec)).as("losing the declaration returns the spec to what it was")
			.isEqualTo(before);
	}

	@Test
	void hashChangesWhenTheToolGroupsFileIsAddedEditedAndRemoved() throws IOException {
		Path spec = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("spec"));
		String before = AgentSpecContentHasher.hash(spec);

		Files.writeString(spec.resolve("tool-groups.yml"), """
				includes:
				  search-tools:
				    tools:
				      - search_web
				""");
		String declared = AgentSpecContentHasher.hash(spec);
		assertThat(declared).as("a spec that grows a tool-groups.yml is not the spec it was").isNotEqualTo(before);

		Files.writeString(spec.resolve("tool-groups.yml"), """
				includes:
				  search-tools:
				    tools:
				      - fetch_page
				""");
		assertThat(AgentSpecContentHasher.hash(spec)).as("an edit inside the file moves it too").isNotEqualTo(declared);

		Files.delete(spec.resolve("tool-groups.yml"));
		assertThat(AgentSpecContentHasher.hash(spec)).as("losing the declaration returns the spec to what it was")
			.isEqualTo(before);
	}

	@Test
	void hashChangesWhenTheMcpFileIsAddedEditedAndRemoved() throws IOException {
		Path spec = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("spec"));
		String before = AgentSpecContentHasher.hash(spec);

		Files.writeString(spec.resolve("mcp.json"), """
				{
				  "mcpServers": {
				    "search-web": {
				      "type": "stdio",
				      "command": "npx",
				      "args": ["-y", "@modelcontextprotocol/server-search"]
				    }
				  }
				}
				""");
		String declared = AgentSpecContentHasher.hash(spec);
		assertThat(declared).as("a spec that grows an mcp.json is not the spec it was").isNotEqualTo(before);

		Files.writeString(spec.resolve("mcp.json"), """
				{
				  "mcpServers": {
				    "search-web": {
				      "type": "stdio",
				      "command": "npx",
				      "args": ["-y", "@modelcontextprotocol/server-fetch"]
				    }
				  }
				}
				""");
		assertThat(AgentSpecContentHasher.hash(spec)).as("an edit inside the file moves it too").isNotEqualTo(declared);

		Files.delete(spec.resolve("mcp.json"));
		assertThat(AgentSpecContentHasher.hash(spec)).as("losing the declaration returns the spec to what it was")
			.isEqualTo(before);
	}

	@Test
	void hashIgnoresNonFormatFiles() throws IOException {
		Path spec = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("spec"));
		String before = AgentSpecContentHasher.hash(spec);

		Files.writeString(spec.resolve("README.md"), "notes about the spec");
		Files.writeString(spec.resolve("steps").resolve("scratch.txt"), "not a step");
		Files.writeString(spec.resolve("types").resolve(".gitkeep"), "changed");

		assertThat(AgentSpecContentHasher.hash(spec)).isEqualTo(before);
	}

	// The sorted order is what keeps the hash stable across filesystems, whose listings
	// disagree: a hash computed here in sorted order must equal the hasher's, so neither
	// a dropped update nor a dropped sort can pass for one.
	@Test
	void hashesTheFormatFilesInSortedPathOrder() throws Exception {
		Path spec = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("spec"));

		MessageDigest digest = MessageDigest.getInstance("SHA-256");
		for (String relative : List.of("goal.yml", "manifest.yml", "steps/say.yml")) {
			digest.update(relative.getBytes(StandardCharsets.UTF_8));
			digest.update((byte) 0);
			digest.update(Files.readAllBytes(spec.resolve(relative)));
			digest.update((byte) 0);
		}

		assertThat(AgentSpecContentHasher.hash(spec)).isEqualTo(HexFormat.of().formatHex(digest.digest()));
	}

	@Test
	void hashIgnoresADirectoryOrANonYamlFileInsideSteps() throws IOException {
		Path spec = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("spec"));
		String before = AgentSpecContentHasher.hash(spec);

		Files.createDirectories(spec.resolve("steps").resolve("nested.yml"));
		Files.writeString(spec.resolve("steps").resolve("notes.txt"), "not a step");

		assertThat(AgentSpecContentHasher.hash(spec)).isEqualTo(before);
	}

}
