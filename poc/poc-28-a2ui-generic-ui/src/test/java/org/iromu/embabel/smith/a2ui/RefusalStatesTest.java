/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import org.iromu.embabel.smith.common.trace.TraceRecord;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The refusal states: a run blocked before executing renders its reason, not an empty
 * surface. The records carry the exact shape a blocked run leaves in the trace store — no
 * steps, no output, the reason in {@code error} under the stable prefix — and the
 * tier-block strings are a recorded run's, so the fixtures are real blocked-run data.
 */
class RefusalStatesTest {

	private static final String TIER_BLOCK = "Run blocked by trust tier: pack 'shell-runner' declares tool group(s) "
			+ "[shell] that require a higher trust tier (granted: standard). Re-run with the higher tier to allow "
			+ "these steps.";

	private static final String LIFECYCLE_BLOCK = "Run blocked by lifecycle state: goal 'explainDone' is exported "
			+ "only by the retired pack 'explain', which was not deployed. Retirement takes a pack out of the "
			+ "library; the documented revival is an explicit rebuild that republishes it.";

	private static TraceRecord blocked(String runId, TraceRecord.PackRef pack, String goal, String error) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs", null, null), pack, goal, "input", null, "standard",
				List.of(), false, error, null);
	}

	private static List<String> componentIds(JsonNode components) {
		var ids = new ArrayList<String>();
		components.forEach((component) -> ids.add(component.get("id").asText()));
		return ids;
	}

	@Test
	void aTierBlockRendersItsReason() throws IOException {
		// The tier block's shape is a recorded blocked run's: the pack ingested, the run
		// never executed, the reason in error.
		var record = blocked("run-tier-block", new TraceRecord.PackRef("explainer", "hash-explainer"),
				"explainerComplete", TIER_BLOCK);
		var emitted = new A2uiEmitter().emit(record, new Presentation("detail", Map.of()), null);
		Fixtures.write("emitted-tier-block", emitted);

		var components = emitted.get(1).get("updateComponents").get("components");
		assertThat(componentIds(components)).contains("reasonLabel", "reason");
		var dataModel = emitted.get(2).get("updateDataModel").get("value");
		assertThat(dataModel.get("error").asText()).isEqualTo(TIER_BLOCK);
	}

	@Test
	void aLifecycleBlockRendersItsReason() throws IOException {
		// The lifecycle block's shape: the retired pack was never ingested, so the record
		// carries no pack at all.
		var record = blocked("run-lifecycle-block", null, "explainDone", LIFECYCLE_BLOCK);
		var emitted = new A2uiEmitter().emit(record, new Presentation("detail", Map.of()), null);
		Fixtures.write("emitted-lifecycle-block", emitted);

		var components = emitted.get(1).get("updateComponents").get("components");
		assertThat(componentIds(components)).contains("reasonLabel", "reason");
		var dataModel = emitted.get(2).get("updateDataModel").get("value");
		assertThat(dataModel.get("error").asText()).isEqualTo(LIFECYCLE_BLOCK);
	}

	@Test
	void aSuccessfulRunCarriesNoRefusalSection() {
		var record = new TraceRecord("run-ok", Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs", null, null),
				new TraceRecord.PackRef("explainer", "hash-explainer"), "explainerComplete", "input", "GOAP",
				"standard", List.of(), true, null, "excerpt");
		var emitted = new A2uiEmitter().emit(record, new Presentation("detail", Map.of()), null);
		var components = emitted.get(1).get("updateComponents").get("components");
		assertThat(componentIds(components)).doesNotContain("reason");
		var dataModel = emitted.get(2).get("updateDataModel").get("value");
		assertThat(dataModel.has("error")).isFalse();
	}

}
