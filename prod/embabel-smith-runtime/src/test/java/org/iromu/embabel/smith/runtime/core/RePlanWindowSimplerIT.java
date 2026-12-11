/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.runtime.TestPacks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
		"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
		"embabel.agent.platform.action-qos.default.max-attempts=1",
		// A dead endpoint fails every invocation, so the 10-attempt data-binding ladder
		// is pure waiting.
		"embabel.agent.platform.llm-operations.data-binding.max-attempts=1" })
class RePlanWindowSimplerIT {

	/**
	 * The goal under test, exported by the pack that reads a brief but does not make one.
	 */
	private static final String GOAL = "reportRead";

	/** The type the goal needs and exactly one pack in the first leg makes. */
	private static final String TYPE = "BriefThing";

	/** The pack retired in both legs. */
	private static final String PRODUCER = "brief-producer";

	/**
	 * The sentence that blames the run's input, which stays for every case that is not a
	 * policy.
	 */
	private static final String INPUT_SENTENCE = "If the input does not satisfy the spec's preconditions";

	@Autowired
	private AgentPlatform platform;

	@Test
	void aRetiredSoleProducerOfTheUnmetTypeIsNamedAsExcludedRatherThanMissing(@TempDir Path tmp) throws Exception {
		Path library = TestPacks.library(tmp, PRODUCER, "report-reader");
		stampRetired(library.resolve(PRODUCER));

		RuntimeCore core = new RuntimeCore(this.platform);
		IngestedSource ingested = core.ingest(TestPacks.resolve(library));
		RunOutcome outcome = core.run(ingested, GOAL, "read the report", null, TrustTier.STANDARD);

		assertThat(ingested.excluded()).as("the retirement was recorded by the ingest")
			.extracting(IngestedSource.ExcludedPack::name)
			.containsExactly(PRODUCER);
		assertThat(outcome.success()).isFalse();
		assertThat(outcome.error()).as("the plan needs %s, which only the retired pack made", TYPE)
			.contains("unmet precondition")
			.contains(TYPE);
		assertThat(outcome.error()).as("and it says a policy took %s away, not that it never existed", TYPE)
			.contains("excluded")
			.contains(PRODUCER)
			.contains("RETIRED");
		assertThat(outcome.error()).as("additive: the input sentence the case already had is untouched")
			.contains(INPUT_SENTENCE);
	}

	@Test
	void aLiveCoProducerOfTheSameTypeLeavesTheOrdinarySentenceInPlace(@TempDir Path tmp) throws Exception {
		Path library = TestPacks.library(tmp, PRODUCER, "report-reader", "second-producer");
		stampRetired(library.resolve(PRODUCER));

		RuntimeCore core = new RuntimeCore(this.platform);
		IngestedSource ingested = core.ingest(TestPacks.resolve(library));
		RunOutcome outcome = core.run(ingested, GOAL, "read the report", null, TrustTier.STANDARD);

		assertThat(ingested.excluded())
			.as("the same retirement is on the record here too, so the difference is the co-producer")
			.extracting(IngestedSource.ExcludedPack::name)
			.containsExactly(PRODUCER);
		assertThat(outcome.error()).as("%s is still made by a live pack, so the plan reaches the goal", TYPE)
			.doesNotContain("unmet precondition");
		assertThat(outcome.error()).as("and no exclusion is blamed for a gap that does not exist")
			.doesNotContain("excluded");
	}

	private static void stampRetired(Path packDir) throws IOException {
		Files.writeString(packDir.resolve(LifecycleSidecar.FILE_NAME), "state: \"RETIRED\"\n");
	}

	@Test
	void theExcludedPackCarriesTheTypesItWouldHaveMade(@TempDir Path tmp) throws Exception {
		Path library = TestPacks.library(tmp, PRODUCER, "report-reader");
		stampRetired(library.resolve(PRODUCER));

		List<String> produced = new RuntimeCore(this.platform).ingest(TestPacks.resolve(library))
			.excluded()
			.get(0)
			.producedTypeNames();

		assertThat(produced).as("what the retirement took out of the library is recorded, not just who left")
			.contains(TYPE);
	}

}
