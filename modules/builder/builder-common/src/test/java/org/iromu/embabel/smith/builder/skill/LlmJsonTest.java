/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Offline tests for the answer-reading layer of the skill build: a model answer is a JSON
 * document that carries code, so it malforms in the ways a code-carrying document does —
 * fenced examples inside its strings, escapes JSON does not define, raw control
 * characters, and the occasional whole-document escaping.
 *
 * @author Ivan Rodriguez
 */
class LlmJsonTest {

	private static final ObjectMapper JSON = new ObjectMapper();

	// A valid answer whose body carries a fenced example — the shape a skill body
	// takes whenever it shows the agent an input format.
	private static final String FENCED_BODY = "{\"description\": \"d\", \"body\": \"## Input\\n\\n"
			+ "The input arrives as JSON:\\n\\n```json\\n{\\\"example\\\": true}\\n```\\n\"}";

	// The whole document escaped as though it sat inside another JSON string.
	private static final String DOUBLE_ENCODED = "{\\\"description\\\": \\\"d\\\", \\\"body\\\": \\\"b\\\"}";

	// A script whose regex carries the backslash the model forgot to escape.
	private static final String UNESCAPED_REGEX = "{\"description\": \"d\", \"body\": \"b\", "
			+ "\"scripts\": [{\"path\": \"scripts/totals.js\", \"content\": \"const re = /\\d+/;\"}]}";

	// A body with a real newline inside its string.
	private static final String RAW_NEWLINE = "{\"description\": \"d\", \"body\": \"line1\nline2\"}";

	private static final String VALID_DOCUMENT = "{\"a\": \"q\\\"b\\\\c\\/d\\be\\bf\\ng\\rh\\ti\\u0041j\", "
			+ "\"n\": null, \"t\": true, \"arr\": [1, 2.5, -3]}";

	@Nested
	class ExtractJson {

		@Test
		void stripsAFenceThatWrapsTheDocument() {
			String answer = "```json\n" + VALID_DOCUMENT + "\n```";

			assertThat(LlmJson.extractJson(answer)).isEqualTo(VALID_DOCUMENT);
		}

		@Test
		void leavesFencesInsideTheDocumentAlone() {
			// The fence sits inside the body string, after the document's own brace;
			// stripping at it would cut the document apart and lose the answer whole.
			assertThat(LlmJson.extractJson("Sure:\n" + FENCED_BODY)).isEqualTo(FENCED_BODY);
			assertThat(LlmJson.extractJson(FENCED_BODY)).isEqualTo(FENCED_BODY);
		}

		@Test
		void stripsProseAroundAFencedDocument() {
			String answer = "Sure, here is the skill:\n```json\n" + VALID_DOCUMENT + "\n```\nHope that helps.";

			assertThat(LlmJson.extractJson(answer)).isEqualTo(VALID_DOCUMENT);
		}

		@Test
		void throwsWhenTheAnswerCarriesNoObject() {
			assertThatThrownBy(() -> LlmJson.extractJson("the model apologised, no JSON here"))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("No JSON object found");
		}

	}

	@Nested
	class Repair {

		@Test
		void repairsADocumentEscapedAsIfInsideAnotherJsonString() throws Exception {
			JsonNode node = JSON.readTree(LlmJson.repair(DOUBLE_ENCODED));

			assertThat(node.path("description").asText()).isEqualTo("d");
			assertThat(node.path("body").asText()).isEqualTo("b");
		}

		@Test
		void keepsTheSourceCharacterOfAnEscapeJsonDoesNotDefine() throws Exception {
			JsonNode node = JSON.readTree(LlmJson.repair(UNESCAPED_REGEX));

			// The backslash is the model's code, not a mistake to drop: the published
			// script must carry the regex it was written with.
			assertThat(node.path("scripts").get(0).path("content").asText()).isEqualTo("const re = /\\d+/;");
		}

		@Test
		void escapesRawControlCharactersInsideStrings() throws Exception {
			JsonNode node = JSON.readTree(LlmJson.repair(RAW_NEWLINE));

			assertThat(node.path("body").asText()).isEqualTo("line1\nline2");
		}

		@Test
		void leavesAValidDocumentByteIdentical() {
			assertThat(LlmJson.repair(VALID_DOCUMENT)).isEqualTo(VALID_DOCUMENT);
		}

	}

	@Nested
	class CallAndParse {

		@Test
		void parsesAMalformedAnswerWithoutSpendingAnotherModelCall() {
			AtomicInteger calls = new AtomicInteger();
			JsonNode answer = LlmJson.callAndParse((system, user) -> {
				calls.incrementAndGet();
				return DOUBLE_ENCODED;
			}, "sys", "user", 3, "the generated skill", (raw) -> JSON.readTree(raw));

			assertThat(calls.get()).isEqualTo(1);
			assertThat(answer.path("description").asText()).isEqualTo("d");
		}

		@Test
		void failsWhenNoAnswerArrivesAtAll() {
			assertThatThrownBy(() -> LlmJson.callAndParse((system, user) -> "no JSON here", "sys", "user", 1,
					"the test answer", (raw) -> JSON.readTree(raw)))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("Failed to obtain the test answer");
		}

	}

}
