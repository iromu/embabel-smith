/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.runtime.AgentSpecRunService.RunResult;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specformat.model.ResponseWidget;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

// The response mapping read off the emitter's own card: each widget kind becomes the
// Adaptive Card element Teams draws, and the runs with nothing to render richly answer
// null so the router falls back to the text card.
class AdaptiveCardEmitterTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Nested
	class WithAResponseMapping {

		@Test
		void rendersEachFieldAsALabelAndAWidget() throws Exception {
			var card = AdaptiveCardEmitter.cardFor(result("answer", "text"));

			var body = card.path("body");
			assertThat(body).hasSize(2);
			assertThat(body.get(0).path("text").asText()).isEqualTo("Answer");
			assertThat(body.get(0).path("weight").asText()).isEqualTo("bolder");
			assertThat(body.get(1).path("type").asText()).isEqualTo("TextBlock");
			assertThat(body.get(1).path("text").asText()).isEqualTo("42");
			assertThat(body.get(1).path("wrap").asBoolean()).isTrue();
		}

		@Test
		void readsAFeldNameAsALabel() {
			var card = AdaptiveCardEmitter.cardFor(result("row_count", "text"));

			assertThat(card.path("body").get(0).path("text").asText()).isEqualTo("Row count");
		}

		@Test
		void rendersACodeFieldAsMonospace() {
			var card = AdaptiveCardEmitter.cardFor(result("sql", "code"));

			assertThat(card.path("body").get(1).path("fontType").asText()).isEqualTo("Monospace");
		}

		@Test
		void rendersAGraphFieldAsAFactSetReadingTheRows() {
			var card = AdaptiveCardEmitter.cardFor(resultWithRows("""
					[{"month": "jan", "value": 1}, {"month": "feb", "value": 3}]
					""", "graph"));

			var facts = card.path("body").get(1);
			assertThat(facts.path("type").asText()).isEqualTo("FactSet");
			assertThat(facts.path("facts")).hasSize(2);
			assertThat(facts.path("facts").get(0).path("title").asText()).isEqualTo("jan");
			assertThat(facts.path("facts").get(0).path("value").asText()).isEqualTo("value: 1");
			assertThat(facts.path("facts").get(1).path("value").asText()).isEqualTo("value: 3");
		}

		@Test
		void namesEveryNumericColumnInAFact() {
			var card = AdaptiveCardEmitter.cardFor(resultWithRows("""
					[{"month": "jan", "revenue": 1, "cost": 2}, {"month": "feb", "revenue": 3, "cost": 4}]
					""", "graph"));

			assertThat(card.path("body").get(1).path("facts").get(0).path("value").asText())
				.isEqualTo("revenue: 1, cost: 2");
		}

		@Test
		void degradesAGraphWithNothingNumericToText() {
			var card = AdaptiveCardEmitter.cardFor(resultWithRows("""
					[{"month": "jan", "note": "quiet"}]
					""", "graph"));

			var widget = card.path("body").get(1);
			assertThat(widget.path("type").asText()).isEqualTo("TextBlock");
			assertThat(widget.path("text").asText()).contains("quiet");
		}

		@Test
		void rendersAStructuredValueAsItsJson() {
			var result = new RunResult(true, null, MAPPER.readTree("""
					{"detail": {"inner": true}}
					"""), null, null, List.of(),
					new Presentation("detail", Map.of(), Map.of("detail", new ResponseWidget("text", null, null))));

			var card = AdaptiveCardEmitter.cardFor(result);

			assertThat(card.path("body").get(1).path("text").asText()).contains("inner");
		}

	}

	@Nested
	class WithNothingToRenderRichly {

		@Test
		void answersNullWhenThePackDeclaresNoResponse() {
			var result = new RunResult(true, "4", null, null, null, List.of(), new Presentation("detail", Map.of()));

			assertThat(AdaptiveCardEmitter.cardFor(result)).isNull();
		}

		@Test
		void answersNullWhenTheRunFailed() {
			var result = new RunResult(false, null, null, "the model refused", null, List.of(),
					new Presentation("detail", Map.of(), Map.of("answer", new ResponseWidget("text", null, null))));

			assertThat(AdaptiveCardEmitter.cardFor(result)).isNull();
		}

		@Test
		void answersNullWhenTheOutputIsNotAnObject() {
			var result = new RunResult(true, "4", null, null, null, List.of(),
					new Presentation("detail", Map.of(), Map.of("answer", new ResponseWidget("text", null, null))));

			assertThat(AdaptiveCardEmitter.cardFor(result)).isNull();
		}

	}

	private static RunResult result(String field, String widget) {
		return new RunResult(true, null, objectOutput("""
				{"%s": "42"}""".formatted(field)), null, null, List.of(), responseOf(field, widget));
	}

	private static RunResult resultWithRows(String rows, String widget) {
		return new RunResult(true, null, objectOutput("""
				{"trend": %s}""".formatted(rows)), null, null, List.of(), responseOf("trend", widget));
	}

	private static tools.jackson.databind.node.ObjectNode objectOutput(String json) {
		try {
			return (tools.jackson.databind.node.ObjectNode) MAPPER.readTree(json);
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static Presentation responseOf(String field, String widget) {
		return new Presentation("detail", Map.of(), Map.of(field, new ResponseWidget(widget, null, null)));
	}

}
