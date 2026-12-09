/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.smith.runtime.TestPacks;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A step the lifecycle excluded and a step that was simply never there are two different
 * findings, and the run report says them in two different sentences.
 *
 * <p>
 * <b>What each sentence sends the reader to.</b> The failure a run reports when its plan
 * cannot reach the goal blames the run's <em>input</em> — "if the input does not satisfy
 * the spec's preconditions, the plan cannot reach the goal" — and that is the right thing
 * to say about an input that does not satisfy them. It is the wrong thing to say about a
 * capability the lifecycle state machine took out of the library: there the input is
 * fine, the pack exists, and the reader's next stop is the pack's lifecycle record.
 * Collapsing the two is what this class exists to prevent, because it sends a reader to
 * rewrite an input that never needed rewriting.
 *
 * <p>
 * <b>The pair, and why the second leg is the one that matters.</b> Both legs retire the
 * same pack, {@code brief-producer}, and in both the ingest records that exclusion — the
 * assertion is made in each leg, so the difference in the messages cannot come from one
 * leg having forgotten to exclude. In the first leg the retired pack is the only producer
 * of the type the goal needs, and the message names it as excluded. In the second a live
 * pack, {@code second-producer}, makes the same type, the plan reaches the goal, and the
 * exclusion sentence is absent. Without that leg, "the sentence is absent" would be
 * satisfied by any failure whatsoever, including the one the first leg just produced.
 *
 * <p>
 * <b>What is deliberately not claimed.</b> The genuinely-absent case — a type no pack
 * ever made — is already pinned by
 * {@code RuntimeCoreIT.unmetPreconditionsFailNamingTheUnmetPrecondition}, which runs the
 * {@code unreachable} pack, and is not repeated here. What this class adds is the third
 * state between "excluded" and "absent" that the retirement creates: a type that is still
 * produced, by somebody else.
 *
 * <p>
 * Offline: the model endpoint is unreachable by property, so a run that reaches its plan
 * fails at the model, which is how the second leg shows the plan really was reachable.
 *
 * @author Ivan Rodriguez
 */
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

	/**
	 * The types the excluded pack is recorded as making, which is what the sentence above
	 * is keyed on. Asserted as a list rather than inferred from the message so a change
	 * to the wording cannot silently empty the comparison.
	 * @throws IOException when the source cannot be read
	 */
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
