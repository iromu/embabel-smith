/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class LayoutDocumentsTest {

	private static final String CATALOG_ID = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json";

	@Nested
	class theBuiltInChat {

		@Test
		void aPlainNameResolvesTheDocumentCarryingTheShellsRoles() {
			assertThat(componentIds(new LayoutDocuments("chat").document())).contains("header", "thread", "composer",
					"agentPicker", "draft", "send");
		}

		@Test
		void aBlankSpecAlsoResolvesTheBuiltInDocument() {
			assertThat(componentIds(new LayoutDocuments("   ").document())).isNotEmpty();
		}

		@Test
		void aNameNoDocumentAnswersStillFallsBackToTheBuiltInChat() {
			assertThat(new LayoutDocuments("no-such-layout").document())
				.isEqualTo(new LayoutDocuments("chat").document());
		}

	}

	@Nested
	class aDocumentThePropertyPointsAt {

		@TempDir
		Path dir;

		@Test
		void aFileUriServesTheDocumentOnDiskRatherThanTheBuiltIn() throws IOException {
			Path layout = this.dir.resolve("shell.json");
			Files.writeString(layout, document("greeting", "Text"), StandardCharsets.UTF_8);
			ArrayNode resolved = new LayoutDocuments("file:" + layout).document();
			assertThat(componentIds(resolved)).contains("greeting").doesNotContain("thread");
		}

		@Test
		void aClasspathUriServesTheResourceItNames() {
			ArrayNode resolved = new LayoutDocuments("classpath:a2ui/layouts/chat.json").document();
			assertThat(componentIds(resolved)).contains("thread");
		}

	}

	@Nested
	class aDocumentThatWillNotServe {

		@TempDir
		Path dir;

		@Test
		void aFileThatIsMissingFallsBackToTheBuiltInChat() {
			ArrayNode resolved = new LayoutDocuments("file:" + this.dir.resolve("absent.json")).document();
			assertThat(componentIds(resolved)).contains("thread");
		}

		@Test
		void aDocumentNamingAComponentOutsideTheCatalogFallsBackToTheBuiltInChat() throws IOException {
			Path layout = this.dir.resolve("rogue.json");
			Files.writeString(layout, document("rogue", "ScriptTag"), StandardCharsets.UTF_8);
			ArrayNode resolved = new LayoutDocuments("file:" + layout).document();
			assertThat(componentIds(resolved)).contains("thread").doesNotContain("rogue");
		}

	}

	private static String document(String id, String type) {
		return """
				[
				  {"version": "1.0", "createSurface": {"surfaceId": "t", "catalogId": "%s"}},
				  {"version": "1.0", "updateComponents": {"surfaceId": "t", "components": [
				    {"id": "root", "component": "Column", "children": ["%s"]},
				    {"id": "%s", "component": "%s", "text": "hi"}
				  ]}},
				  {"version": "1.0", "updateDataModel": {"surfaceId": "t", "value": {}}}
				]
				""".formatted(CATALOG_ID, id, id, type);
	}

	private static List<String> componentIds(ArrayNode document) {
		List<String> ids = new ArrayList<>();
		for (var message : document) {
			var update = message.get("updateComponents");
			if (update == null) {
				continue;
			}
			for (var component : update.get("components")) {
				ids.add(component.get("id").asText());
			}
		}
		return ids;
	}

}
