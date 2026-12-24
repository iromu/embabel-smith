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
	void aReferenceDeclarationIsHashedWithItsStepWhileTheMaterialItPointsAtStaysOutOfTheHash() throws IOException {
		Path pack = writer.write(SampleAgentSpecs.explainer(), temp.resolve("pack"));
		String before = PackContentHasher.hash(pack);

		Path step = pack.resolve("steps").resolve("extractTopic.yml");
		Files.writeString(step, Files.readString(step) + "references:\n  - name: guide\n    kind: directory\n"
				+ "    path: references\n");
		String declared = PackContentHasher.hash(pack);
		assertThat(declared).as("a declaration is hashed with the step that carries it").isNotEqualTo(before);

		Files.createDirectories(pack.resolve("references"));
		Files.writeString(pack.resolve("references/guide.md"), "The domain, carried by the pack.\n");

		assertThat(PackContentHasher.hash(pack)).as("the material a declaration points at is not pack surface")
			.isEqualTo(declared);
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
	void hashChangesWhenTheToolGroupsFileIsAddedEditedAndRemoved() throws IOException {
		Path pack = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("pack"));
		String before = PackContentHasher.hash(pack);

		Files.writeString(pack.resolve("tool-groups.yml"), """
				includes:
				  search-tools:
				    tools:
				      - search_web
				""");
		String declared = PackContentHasher.hash(pack);
		assertThat(declared).as("a pack that grows a tool-groups.yml is not the pack it was").isNotEqualTo(before);

		Files.writeString(pack.resolve("tool-groups.yml"), """
				includes:
				  search-tools:
				    tools:
				      - fetch_page
				""");
		assertThat(PackContentHasher.hash(pack)).as("an edit inside the file moves it too").isNotEqualTo(declared);

		Files.delete(pack.resolve("tool-groups.yml"));
		assertThat(PackContentHasher.hash(pack)).as("losing the declaration returns the pack to what it was")
			.isEqualTo(before);
	}

	@Test
	void hashChangesWhenTheMcpFileIsAddedEditedAndRemoved() throws IOException {
		Path pack = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("pack"));
		String before = PackContentHasher.hash(pack);

		Files.writeString(pack.resolve("mcp.json"), """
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
		String declared = PackContentHasher.hash(pack);
		assertThat(declared).as("a pack that grows an mcp.json is not the pack it was").isNotEqualTo(before);

		Files.writeString(pack.resolve("mcp.json"), """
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
		assertThat(PackContentHasher.hash(pack)).as("an edit inside the file moves it too").isNotEqualTo(declared);

		Files.delete(pack.resolve("mcp.json"));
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

	// The sorted order is what keeps the hash stable across filesystems, whose listings
	// disagree: a hash computed here in sorted order must equal the hasher's, so neither
	// a dropped update nor a dropped sort can pass for one.
	@Test
	void hashesTheFormatFilesInSortedPathOrder() throws Exception {
		Path pack = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("pack"));

		MessageDigest digest = MessageDigest.getInstance("SHA-256");
		for (String relative : List.of("goal.yml", "manifest.yml", "steps/say.yml")) {
			digest.update(relative.getBytes(StandardCharsets.UTF_8));
			digest.update((byte) 0);
			digest.update(Files.readAllBytes(pack.resolve(relative)));
			digest.update((byte) 0);
		}

		assertThat(PackContentHasher.hash(pack)).isEqualTo(HexFormat.of().formatHex(digest.digest()));
	}

	@Test
	void hashIgnoresADirectoryOrANonYamlFileInsideSteps() throws IOException {
		Path pack = writer.write(SampleAgentSpecs.singleStep(), temp.resolve("pack"));
		String before = PackContentHasher.hash(pack);

		Files.createDirectories(pack.resolve("steps").resolve("nested.yml"));
		Files.writeString(pack.resolve("steps").resolve("notes.txt"), "not a step");

		assertThat(PackContentHasher.hash(pack)).isEqualTo(before);
	}

}
