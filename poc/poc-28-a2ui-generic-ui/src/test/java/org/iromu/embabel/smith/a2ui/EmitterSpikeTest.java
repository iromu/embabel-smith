/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.common.trace.TraceRecord;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The claim's Java half: a TraceRecord plus a declaration produce an A2UI message array.
 * The array is handed to the headless renderer test through {@link Fixtures}, and the
 * structural assertions here pin the shape the renderer test then proves presentable.
 */
class EmitterSpikeTest {

	static TraceRecord explainerRecord() {
		return new TraceRecord("run-detail-1", Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/explainer", null, null),
				new TraceRecord.PackRef("explainer", "hash-explainer"), "explainerComplete", "A topic to explain",
				"GOAP", "standard",
				List.of(new TraceRecord.StepRecord("userInput", "completed", 5L, "collected the topic"),
						new TraceRecord.StepRecord("backgroundMessage", "completed", 120L, "wrote the background")),
				true, null, "The explainer output excerpt");
	}

	@Test
	void theEmittedArrayIsHandedToTheRendererTest() throws IOException {
		var emitted = new A2uiEmitter().emit(explainerRecord(), new Presentation("detail", Map.of()), null);
		var path = Fixtures.write("emitted-detail", emitted);
		assertThat(path).exists();
	}

	@Nested
	class Structure {

		@Test
		void theArrayCarriesTheThreeServerMessagesInOrder() {
			var emitted = new A2uiEmitter().emit(explainerRecord(), new Presentation("detail", Map.of()), null);
			assertThat(emitted).hasSize(3);
			assertThat(emitted.get(0).has("createSurface")).isTrue();
			assertThat(emitted.get(1).has("updateComponents")).isTrue();
			assertThat(emitted.get(2).has("updateDataModel")).isTrue();
			for (var message : emitted) {
				assertThat(message.get("version").asText()).isEqualTo("1.0");
			}
		}

		@Test
		void theGraphIsRootConnectedWithUniqueIds() {
			var emitted = new A2uiEmitter().emit(explainerRecord(), new Presentation("detail", Map.of()), null);
			var components = emitted.get(1).get("updateComponents").get("components");
			var ids = components.findValuesAsText("id");
			assertThat(ids).doesNotHaveDuplicates();
			assertThat(ids).contains("root");
		}

		@Test
		void anUnknownFlowIsRefusedRatherThanRendered() {
			assertThatThrownBy(
					() -> new A2uiEmitter().emit(explainerRecord(), new Presentation("carousel", Map.of()), null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("carousel");
		}

	}

}
