/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.hitl;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessRepository;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.core.DomainInstanceKt;
import com.embabel.agent.core.ProcessOptions;
import com.embabel.agent.core.hitl.FormBindingRequest;
import com.embabel.agent.core.hitl.FormResponse;
import com.embabel.agent.core.hitl.ResponseImpact;
import com.embabel.agent.core.persistence.BlackboardEntryDeserializationContext;
import com.embabel.agent.core.persistence.BlackboardEntrySerializationContext;
import com.embabel.agent.core.persistence.SerializedBlackboardValue;
import com.embabel.agent.spi.persistence.AgentProcessPersistence;
import com.embabel.agent.spi.persistence.SerializedAgentProcessSnapshot;
import com.embabel.agent.spi.support.InMemoryAgentProcessRepository;
import com.embabel.agent.spi.support.persistence.JacksonBlackboardEntrySerializer;
import com.embabel.agent.spi.support.persistence.LifecycleCheckpointPolicy;
import com.embabel.ux.form.Button;
import com.embabel.ux.form.Control;
import com.embabel.ux.form.Form;
import com.embabel.ux.form.FormSubmission;
import com.embabel.ux.form.TextField;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Page 05 scope C's prerequisite on upstream primitives alone: can a form step over a
 * declared dynamic output type park, survive a restart, and be resumed by a submission?
 * The run parks through the platform's type-agnostic catch, the checkpoint reaches a
 * file-backed store, a fresh decorated repository restores it, and the submission binds
 * the tagged carrier that completes the goal. No model call is possible: the goal plans
 * on GOAP alone and the action is hand-crafted.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest
class HitlFormStepIT {

	@TestConfiguration
	static class StoreConfiguration {

		@Bean
		FileAgentProcessSnapshotStore snapshotStore() throws IOException {
			return new FileAgentProcessSnapshotStore(Files.createTempDirectory("poc-31-snapshots"));
		}

		@Bean
		AwaitableSerializer awaitableSerializer() {
			return new AwaitableSerializer();
		}

	}

	@Autowired
	private AgentPlatform platform;

	@Autowired
	private FileAgentProcessSnapshotStore store;

	private AgentProcess parkNewRun(String agentName) {
		Agent agent = HitlPocAgent.build(agentName);
		this.platform.deploy(agent);
		return this.platform.runAgentFrom(agent, new ProcessOptions(), Map.of());
	}

	@Test
	void theRunParksAtTheFormStepAndTheCheckpointReachesTheStore() {
		AgentProcess process = parkNewRun("hitl-poc-park");

		assertThat(process.getStatus()).isEqualTo(AgentProcessStatusCode.WAITING);
		assertThat(process.lastResult()).isInstanceOf(DynamicFormAwaitable.class);
		DynamicFormAwaitable awaitable = (DynamicFormAwaitable) process.lastResult();

		// The form carries one control per declared property, plus the submit button.
		Form form = awaitable.getPayload();
		assertThat(form.getControls()).extracting(Control::getId).contains("targetTemperature", "mode");
		assertThat(form.getControls()).anyMatch((Control control) -> control instanceof Button);
		assertThat(form.getControls())
			.allMatch((Control control) -> control instanceof TextField || control instanceof Button);

		// The checkpoint is on disk, under the process's own id.
		SerializedAgentProcessSnapshot snapshot = this.store.findLatestByProcessId(process.getId());
		assertThat(snapshot).isNotNull();
		assertThat(snapshot.getAgentName()).isEqualTo("hitl-poc-park");
		assertThat(snapshot.getStatus()).isEqualTo(AgentProcessStatusCode.WAITING);
		assertThat(snapshot.getPayload()).isNotEmpty();
	}

	@Test
	void aRestartRestoresTheParkedRunAndASubmissionResumesItToCompletion() {
		AgentProcess process = parkNewRun("hitl-poc-restart");
		String processId = process.getId();

		// The restart: a fresh runtime repository over the same store. The live process
		// is gone from memory; the checkpoint is not. The wiring mirrors the platform's
		// own: the same mapper, the same agents, the same lifecycle policy, the same
		// custom serializer the context registered.
		AgentProcessRepository restarted = AgentProcessPersistence.INSTANCE.persistentRepository(
				new InMemoryAgentProcessRepository(), this.store, this.platform.getPlatformServices().getObjectMapper(),
				this.platform::agents, this.platform::getPlatformServices, LifecycleCheckpointPolicy.INSTANCE,
				List.of(new AwaitableSerializer()), Clock.systemUTC());

		AgentProcess restored = restarted.findById(processId);
		assertThat(restored).isNotNull();
		assertThat(restored.getStatus()).isEqualTo(AgentProcessStatusCode.WAITING);
		assertThat(restored.lastResult()).isInstanceOf(DynamicFormAwaitable.class);
		DynamicFormAwaitable awaitable = (DynamicFormAwaitable) restored.lastResult();
		assertThat(awaitable.getType().getName()).isEqualTo(HitlPocAgent.TYPE_NAME);
		assertThat(awaitable.getId()).isEqualTo(((DynamicFormAwaitable) process.lastResult()).getId());

		// The surface's round-trip: the submit event's context comes back as a
		// submission carrying the rendered form's id and the filled data model's values.
		Map<String, Object> submitted = new LinkedHashMap<>();
		submitted.put("targetTemperature", "88.5");
		submitted.put("mode", "cooling");
		FormResponse response = new FormResponse(UUID.randomUUID().toString(), awaitable.getId(),
				new FormSubmission(awaitable.getPayload().getId(), submitted, UUID.randomUUID().toString(),
						Instant.now()),
				false, Instant.now());

		assertThat(awaitable.onResponse(response, restored)).isEqualTo(ResponseImpact.UPDATED);
		restored.run();

		assertThat(restored.getStatus()).isEqualTo(AgentProcessStatusCode.COMPLETED);
		assertThat(restored.lastResult()).isInstanceOf(Map.class);
		@SuppressWarnings("unchecked")
		Map<String, Object> carrier = (Map<String, Object>) restored.lastResult();
		assertThat(carrier.get(DomainInstanceKt.TYPE_NAME_KEY)).isEqualTo(HitlPocAgent.TYPE_NAME);
		assertThat(carrier.get("targetTemperature")).isEqualTo(88.5);
		assertThat(carrier.get("mode")).isEqualTo("cooling");
	}

	@Test
	void theJacksonFallbackCannotRestoreTheCustomAwaitable() {
		DynamicFormAwaitable original = new DynamicFormAwaitable(HitlPocAgent.setpointType(), HitlPocAgent.BINDING,
				"Approve the setpoints");
		JacksonBlackboardEntrySerializer fallback = new JacksonBlackboardEntrySerializer(
				this.platform.getPlatformServices().getObjectMapper());

		Throwable failure = catchThrowable(() -> {
			SerializedBlackboardValue value = fallback.serialize(original, new BlackboardEntrySerializationContext());
			Object restored = fallback.deserialize(value, new BlackboardEntryDeserializationContext());
			assertThat(restored).isInstanceOf(DynamicFormAwaitable.class);
		});
		assertThat(failure).as("the Jackson fallback must not restore the custom awaitable").isNotNull();
	}

	@Test
	void theJacksonFallbackCannotRestoreTheStandardFormAwaitableEither() {
		Form form = DynamicFormAwaitable.buildForm(HitlPocAgent.setpointType(), "Approve the setpoints");
		FormBindingRequest<SetpointForm> request = new FormBindingRequest(form, SetpointForm.class);
		JacksonBlackboardEntrySerializer fallback = new JacksonBlackboardEntrySerializer(
				this.platform.getPlatformServices().getObjectMapper());

		Throwable failure = catchThrowable(() -> {
			SerializedBlackboardValue value = fallback.serialize(request, new BlackboardEntrySerializationContext());
			Object restored = fallback.deserialize(value, new BlackboardEntryDeserializationContext());
			assertThat(restored).isInstanceOf(FormBindingRequest.class);
		});
		assertThat(failure).as("the Jackson fallback must not restore the standard form awaitable either").isNotNull();
	}

	@Test
	void theCustomSerializerRoundTripsTheAwaitableUnderThePlatformMapper() {
		DynamicFormAwaitable original = new DynamicFormAwaitable(HitlPocAgent.setpointType(), HitlPocAgent.BINDING,
				"Approve the setpoints");
		AwaitableSerializer serializer = new AwaitableSerializer();

		SerializedBlackboardValue value = serializer.serialize(original, new BlackboardEntrySerializationContext());
		assertThat(value.getTypeName()).isEqualTo(AwaitableSerializer.MARKER);
		DynamicFormAwaitable restored = (DynamicFormAwaitable) serializer.deserialize(value,
				new BlackboardEntryDeserializationContext());
		assertThat(restored.getId()).isEqualTo(original.getId());
		assertThat(restored.getBindingName()).isEqualTo(original.getBindingName());
		assertThat(restored.getType().getName()).isEqualTo(HitlPocAgent.TYPE_NAME);
		assertThat(restored.getPayload().getControls()).hasSize(original.getPayload().getControls().size());
	}

}
