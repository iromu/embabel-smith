/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessRepository;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.core.DomainInstanceKt;
import com.embabel.agent.spi.persistence.AgentProcessPersistence;
import com.embabel.agent.spi.persistence.SerializedAgentProcessSnapshot;
import com.embabel.agent.spi.support.InMemoryAgentProcessRepository;
import com.embabel.agent.spi.support.persistence.InMemoryAgentProcessSnapshotStore;
import com.embabel.agent.spi.support.persistence.LifecycleCheckpointPolicy;
import com.embabel.ux.form.Button;
import com.embabel.ux.form.Control;
import com.embabel.ux.form.Form;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.FormStepSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Task 4.4's gate: a spec whose only step is a {@code form} step ingests, runs, and parks
 * at the form step through the platform's type-agnostic catch; the parked run checkpoints
 * to the snapshot store under the lifecycle policy; a submission resumes it to completion
 * with the declared output type as the carrier; and a host restart — a fresh runtime
 * repository over the same store — keeps the parked run resumable. The plan is GOAP alone
 * and the form step calls no model, so the boot's inert endpoint is never touched.
 */
@SpringBootTest
class FormStepIT {

	@TestConfiguration
	static class StoreConfiguration {

		@Bean
		InMemoryAgentProcessSnapshotStore snapshotStore() {
			return new InMemoryAgentProcessSnapshotStore();
		}

	}

	@Autowired
	private AgentPlatform platform;

	@Autowired
	private InMemoryAgentProcessSnapshotStore store;

	private RuntimeCore core;

	// One runtime per test: the resume path resolves the guardrail spec through the
	// core's own ingest record, and a resumed run with no such record fails closed
	// rather than delivering unchecked output.
	@BeforeEach
	void freshRuntime() {
		this.core = new RuntimeCore(this.platform);
	}

	@Test
	void aRunParksAtTheFormStepAndASubmissionResumesItToTheDeclaredOutput(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = ingestFormSpec(tmp);

		RunOutcome outcome = this.core.run(ingested, "setpointsApproved", "adjust the setpoints", null,
				TrustTier.STANDARD);

		// The run parked rather than failed: the form step threw the awaitable through
		// ActionRunner's catch, and the outcome says it is waiting.
		assertThat(outcome.process().getStatus()).isEqualTo(AgentProcessStatusCode.WAITING);
		assertThat(outcome.process().lastResult()).isInstanceOf(FormAwaitable.class);
		assertThat(outcome.error()).contains("parked").contains("WAITING");

		FormAwaitable awaitable = (FormAwaitable) outcome.process().lastResult();
		// One control per declared property, plus the submit button.
		Form form = awaitable.getPayload();
		assertThat(form.getControls()).extracting(Control::getId).contains("targetTemperature", "mode");
		assertThat(form.getControls()).anyMatch((Control control) -> control instanceof Button);

		// The checkpoint reached the store under the process's own id.
		SerializedAgentProcessSnapshot snapshot = this.store.findLatestByProcessId(outcome.process().getId());
		assertThat(snapshot).isNotNull();
		assertThat(snapshot.getStatus()).isEqualTo(AgentProcessStatusCode.WAITING);

		// The submission binds the declared output type and completes the goal.
		RunOutcome resumed = this.core.resume(outcome.process().getId(),
				Map.of("targetTemperature", "88.5", "mode", "cooling"));

		assertThat(resumed.success()).isTrue();
		assertThat(resumed.outputJson().get(DomainInstanceKt.TYPE_NAME_KEY).asString()).isEqualTo("SetpointApproval");
		assertThat(resumed.outputJson().get("targetTemperature").asDouble()).isEqualTo(88.5);
		assertThat(resumed.outputJson().get("mode").asString()).isEqualTo("cooling");
	}

	@Test
	void aHostRestartKeepsTheParkedRunResumable(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = ingestFormSpec(tmp);
		AgentProcess process = this.core
			.run(ingested, "setpointsApproved", "adjust the setpoints", null, TrustTier.STANDARD)
			.process();
		String processId = process.getId();

		// The restart: a fresh runtime repository over the same store. The live process
		// is gone from memory; the checkpoint is not. The wiring mirrors the platform's
		// own: the same mapper, the same agents, the same lifecycle policy, and the
		// serializer the context registered.
		AgentProcessRepository restarted = AgentProcessPersistence.INSTANCE.persistentRepository(
				new InMemoryAgentProcessRepository(), this.store, this.platform.getPlatformServices().getObjectMapper(),
				this.platform::agents, this.platform::getPlatformServices, LifecycleCheckpointPolicy.INSTANCE,
				List.of(new FormAwaitableSerializer()), Clock.systemUTC());

		AgentProcess restored = restarted.findById(processId);
		assertThat(restored).isNotNull();
		assertThat(restored.getStatus()).isEqualTo(AgentProcessStatusCode.WAITING);
		assertThat(restored.lastResult()).isInstanceOf(FormAwaitable.class);
		FormAwaitable awaitable = (FormAwaitable) restored.lastResult();
		assertThat(awaitable.getType().getName()).isEqualTo("SetpointApproval");
		assertThat(awaitable.getId()).isEqualTo(((FormAwaitable) process.lastResult()).getId());

		// The resumed run produces the declared output type, as the live leg does.
		Map<String, Object> submitted = new LinkedHashMap<>();
		submitted.put("targetTemperature", "88.5");
		submitted.put("mode", "cooling");
		RunOutcome resumed = this.core.resume(restored, submitted);

		assertThat(resumed.success()).isTrue();
		assertThat(resumed.outputJson().get(DomainInstanceKt.TYPE_NAME_KEY).asString()).isEqualTo("SetpointApproval");
		assertThat(resumed.outputJson().get("mode").asString()).isEqualTo("cooling");
	}

	@Test
	void aRunOfASpecRetiredAfterTheParkIsRefusedOnResume(@TempDir Path tmp) throws Exception {
		IngestedSource ingested = ingestFormSpec(tmp);
		RunOutcome outcome = this.core.run(ingested, "setpointsApproved", "adjust the setpoints", null,
				TrustTier.STANDARD);
		assertThat(outcome.process().getStatus()).isEqualTo(AgentProcessStatusCode.WAITING);

		// The retire lands on disk after the park. The fresh-run block is pinned in
		// RuntimeCoreIT; this is the resume leg — retirement must revoke the parked run
		// too.
		Files.writeString(tmp.resolve("library").resolve("approval").resolve(LifecycleSidecar.FILE_NAME),
				"state: RETIRED\n");

		assertThatThrownBy(() -> this.core.resume(outcome.process().getId(),
				Map.of("targetTemperature", "88.5", "mode", "cooling")))
			.isInstanceOf(LifecycleBlockedException.class)
			.hasMessageContaining(LifecycleBlockedException.PREFIX);

		// The refusal happens before the submission binds, so the run stays parked.
		AgentProcess process = this.platform.getAgentProcess(outcome.process().getId());
		assertThat(process.getStatus()).isEqualTo(AgentProcessStatusCode.WAITING);
	}

	// The spec written by the format's own writer, so the runtime leg is proven against
	// the bytes the writer emits, not a hand-made directory.
	private IngestedSource ingestFormSpec(Path tmp) throws Exception {
		Path library = tmp.resolve("library");
		new AgentSpecWriter().write(formSpec(), library.resolve("approval"));

		ResolvedSpecSource resolved = SpecSource.parse("folder:" + library).resolve();
		assertThat(resolved.warnings()).as("the form spec validates").isEmpty();
		return this.core.ingest(resolved);
	}

	private static AgentSpec formSpec() {
		GoalStepSpec goal = new GoalStepSpec("goal", "setpointsApproved", "The setpoints are approved",
				"SetpointApproval", true);
		FormStepSpec form = FormStepSpec.form("approveSetpoints", "Approve the setpoints", "Approve the setpoints",
				"SetpointApproval");
		DynamicTypeDef type = new DynamicTypeDef("SetpointApproval", "The setpoints the operator approved",
				List.of(new PropertyDef("targetTemperature", "number", "the target temperature"),
						new PropertyDef("mode", "string", "the mode")),
				List.of(), true);
		return new AgentSpec(new AgentSpecManifest("approval", "1.0.0"), goal, null, List.of(), List.of(form),
				List.of(type), null);
	}

}
