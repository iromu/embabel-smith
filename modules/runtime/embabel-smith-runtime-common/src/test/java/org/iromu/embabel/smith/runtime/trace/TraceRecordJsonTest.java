/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.trace;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.common.trace.TraceRecord;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TraceRecordJsonTest {

	private final TraceRecordJson codec = new TraceRecordJson();

	@Nested
	class ASuccessfulRun {

		@Test
		void serializesToTheGoldenFixture() throws Exception {
			assertMatchesGolden(sampleRecord(), "trace-success.json");
		}

	}

	@Nested
	class AFailedRunWithNullOptionalFields {

		@Test
		void serializesToTheGoldenFixture() throws Exception {
			assertMatchesGolden(failedRecord(), "trace-failure.json");
		}

	}

	@Test
	void roundTrips() {
		assertThat(codec.deserialize(codec.serialize(sampleRecord()))).isEqualTo(sampleRecord());
	}

	@Test
	void rejectsCorruptLines() {
		assertThatThrownBy(() -> codec.deserialize("{not a trace record")).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("not a valid trace record");
	}

	// Compared as trees, not bytes: the JSONL contract is fields and
	// values, not whitespace or field order. A failing golden must be
	// regenerated deliberately; the codec rejects unknown fields on read.
	private void assertMatchesGolden(TraceRecord record, String goldenName) throws Exception {
		Path golden = Path.of(TraceRecordJsonTest.class.getResource("/golden/" + goldenName).toURI());
		ObjectMapper mapper = new ObjectMapper();
		assertThat(mapper.readTree(codec.serialize(record))).as(goldenName)
			.isEqualTo(mapper.readTree(Files.readString(golden, StandardCharsets.UTF_8)));
	}

	private static TraceRecord sampleRecord() {
		return new TraceRecord("run-1", Instant.parse("2026-11-05T12:00:00Z"),
				new TraceRecord.SourceRef("git:example.com/repo.git@main", "main", "abc123"),
				new TraceRecord.PackRef("explainer", "sha256:deadbeef"), "explainerDone",
				"Explain how a coffee machine works", "GOAP", "standard",
				List.of(new TraceRecord.StepRecord("extractTopic", "completed", 1234, "excerpt")), true, null,
				"output excerpt");
	}

	private static TraceRecord failedRecord() {
		return new TraceRecord("run-2", Instant.parse("2026-11-05T12:00:00Z"),
				new TraceRecord.SourceRef("folder:/tmp/packs", null, null), null, "nope", "input", null, "standard",
				List.of(), false, "the error", null);
	}

}
