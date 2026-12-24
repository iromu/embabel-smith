/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.hitl;

import com.embabel.agent.core.persistence.BlackboardEntryDeserializationContext;
import com.embabel.agent.core.persistence.BlackboardEntrySerializationContext;
import com.embabel.agent.core.persistence.SerializedBlackboardValue;
import com.embabel.agent.spi.support.persistence.JacksonBlackboardEntrySerializer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * The serialization leg of the checkpoint claim, without a platform: the custom
 * serializer round-trips the awaitable on its own DTO shape, and the Jackson fallback —
 * the wall the custom serializer exists for — cannot restore it.
 *
 * @author Ivan Rodriguez
 */
class AwaitableSerializationTest {

	@Test
	void theCustomSerializerRoundTripsTheAwaitableWithoutThePlatform() {
		DynamicFormAwaitable original = new DynamicFormAwaitable(HitlPocAgent.setpointType(), HitlPocAgent.BINDING,
				"Approve the setpoints");
		AwaitableSerializer serializer = new AwaitableSerializer();

		assertThat(serializer.supportsSerialization(original)).isTrue();
		assertThat(serializer.supportsSerialization("not an awaitable")).isFalse();

		SerializedBlackboardValue value = serializer.serialize(original, new BlackboardEntrySerializationContext());
		assertThat(serializer.supportsDeserialization(value)).isTrue();
		assertThat(value.getTypeName()).isEqualTo(AwaitableSerializer.MARKER);

		DynamicFormAwaitable restored = (DynamicFormAwaitable) serializer.deserialize(value,
				new BlackboardEntryDeserializationContext());
		assertThat(restored.getId()).isEqualTo(original.getId());
		assertThat(restored.getBindingName()).isEqualTo(original.getBindingName());
		assertThat(restored.getType().getName()).isEqualTo(HitlPocAgent.TYPE_NAME);
		assertThat(restored.getType().getProperties()).hasSize(2);
		assertThat(restored.getPayload().getControls()).hasSize(original.getPayload().getControls().size());
		assertThat(restored.getPayload().getTitle()).isEqualTo("Approve the setpoints");
	}

	@Test
	void theJacksonFallbackChainCannotRestoreTheAwaitable() {
		DynamicFormAwaitable original = new DynamicFormAwaitable(HitlPocAgent.setpointType(), HitlPocAgent.BINDING,
				"Approve the setpoints");
		JacksonBlackboardEntrySerializer fallback = new JacksonBlackboardEntrySerializer(new ObjectMapper());

		Throwable failure = catchThrowable(() -> {
			SerializedBlackboardValue value = fallback.serialize(original, new BlackboardEntrySerializationContext());
			Object restored = fallback.deserialize(value, new BlackboardEntryDeserializationContext());
			assertThat(restored).isInstanceOf(DynamicFormAwaitable.class);
		});
		assertThat(failure).as("the Jackson fallback must not restore the custom awaitable").isNotNull();
	}

}
