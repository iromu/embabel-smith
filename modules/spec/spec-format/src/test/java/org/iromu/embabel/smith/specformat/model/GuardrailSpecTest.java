/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import org.iromu.embabel.smith.specformat.io.Json;
import org.iromu.embabel.smith.specformat.io.Yaml;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GuardrailSpecTest {

	@Nested
	class Construction {

		@Test
		void carriesEveryDeclaredField() {
			GuardrailSpec rail = new GuardrailSpec("model-based", "typed-object", "hallucination", null,
					"Is the claim grounded in the sources?", "amount > 0", "INFO");

			assertThat(rail.kind()).isEqualTo("model-based");
			assertThat(rail.target()).isEqualTo("typed-object");
			assertThat(rail.concern()).isEqualTo("hallucination");
			assertThat(rail.pattern()).isNull();
			assertThat(rail.prompt()).isEqualTo("Is the claim grounded in the sources?");
			assertThat(rail.expression()).isEqualTo("amount > 0");
			assertThat(rail.severity()).isEqualTo("INFO");
		}

		@Test
		void theSixArgumentConstructorDefaultsSeverityToWarning() {
			GuardrailSpec rail = new GuardrailSpec("deterministic", "reply", "secrets", "sk-abc123", null, null);

			assertThat(rail.severity()).isEqualTo("WARNING");
		}

	}

	@Nested
	class RequiredFields {

		@Test
		void refusesANullKind() {
			assertThatThrownBy(() -> new GuardrailSpec(null, "reply", "secrets", null, null, null, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("kind");
		}

		@Test
		void refusesABlankKind() {
			assertThatThrownBy(() -> new GuardrailSpec(" ", "reply", "secrets", null, null, null, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("kind");
		}

		@Test
		void refusesANullTarget() {
			assertThatThrownBy(() -> new GuardrailSpec("deterministic", null, "secrets", null, null, null, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("target");
		}

		@Test
		void refusesABlankTarget() {
			assertThatThrownBy(() -> new GuardrailSpec("deterministic", " ", "secrets", null, null, null, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("target");
		}

		@Test
		void refusesANullConcern() {
			assertThatThrownBy(() -> new GuardrailSpec("deterministic", "reply", null, null, null, null, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("concern");
		}

		@Test
		void refusesABlankConcern() {
			assertThatThrownBy(() -> new GuardrailSpec("deterministic", "reply", " ", null, null, null, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("concern");
		}

	}

	@Nested
	class SeverityDefaulting {

		@Test
		void defaultsANullSeverityToWarning() {
			GuardrailSpec rail = new GuardrailSpec("deterministic", "reply", "secrets", "sk-abc123", null, null, null);

			assertThat(rail.severity()).isEqualTo("WARNING");
		}

		@Test
		void defaultsABlankSeverityToWarning() {
			GuardrailSpec rail = new GuardrailSpec("deterministic", "reply", "secrets", "sk-abc123", null, null, "");

			assertThat(rail.severity()).isEqualTo("WARNING");
		}

	}

	@Nested
	class DerivedPredicates {

		@Test
		void tellsTheDeterministicRailFromTheModelBasedOne() {
			GuardrailSpec deterministic = new GuardrailSpec("deterministic", "reply", "secrets", "sk-", null, null);
			GuardrailSpec modelBased = new GuardrailSpec("model-based", "reply", "policy", null, "Check policy.", null);

			assertThat(deterministic.isDeterministic()).isTrue();
			assertThat(deterministic.isModelBased()).isFalse();
			assertThat(modelBased.isDeterministic()).isFalse();
			assertThat(modelBased.isModelBased()).isTrue();
		}

		@Test
		void onlyACriticalSeverityBlocks() {
			GuardrailSpec critical = new GuardrailSpec("deterministic", "reply", "secrets", "sk-", null, null,
					"CRITICAL");
			GuardrailSpec warning = new GuardrailSpec("deterministic", "reply", "secrets", "sk-", null, null,
					"WARNING");

			assertThat(critical.isBlocking()).isTrue();
			assertThat(warning.isBlocking()).isFalse();
		}

	}

	@Nested
	class Serialization {

		@Test
		void writesAndReadsBackThroughYaml() throws Exception {
			GuardrailSpec rail = new GuardrailSpec("deterministic", "reply", "secrets", "sk-abc123", null, null,
					"CRITICAL");

			String yaml = Yaml.mapper().writeValueAsString(rail);

			assertThat(yaml).contains("kind:")
				.contains("deterministic")
				.contains("target:")
				.contains("reply")
				.contains("concern:")
				.contains("secrets")
				.contains("pattern:")
				.contains("sk-abc123")
				.contains("severity:")
				.contains("CRITICAL");
			// The derived getters are runtime predicates, not format keys: they must
			// not leak into the serialized form as blocking/deterministic/modelBased.
			assertThat(yaml).doesNotContain("blocking").doesNotContain("modelBased").doesNotContain("deterministic:");
			assertThat(Yaml.mapper().readValue(yaml, GuardrailSpec.class)).isEqualTo(rail);
		}

		@Test
		void writesAndReadsBackThroughJson() throws Exception {
			GuardrailSpec rail = new GuardrailSpec("model-based", "reply", "policy", null, "Check company policy.",
					null, "WARNING");

			String json = Json.mapper().writeValueAsString(rail);

			assertThat(json).contains("model-based")
				.contains("reply")
				.contains("policy")
				.contains("Check company policy.")
				.contains("WARNING");
			assertThat(json).doesNotContain("blocking")
				.doesNotContain("modelBased")
				.doesNotContain("\"deterministic\":");
			assertThat(Json.mapper().readValue(json, GuardrailSpec.class)).isEqualTo(rail);
		}

	}

}
