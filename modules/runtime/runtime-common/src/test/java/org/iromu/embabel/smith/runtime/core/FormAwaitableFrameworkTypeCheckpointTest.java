/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.List;

import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.DynamicType;
import com.embabel.agent.core.JvmType;
import com.embabel.agent.core.ValuePropertyDefinition;
import com.embabel.agent.core.persistence.BlackboardEntryDeserializationContext;
import com.embabel.agent.core.persistence.BlackboardEntrySerializationContext;
import com.embabel.agent.core.persistence.SerializedBlackboardValue;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.ux.form.Button;
import com.embabel.ux.form.Control;
import com.embabel.ux.form.Form;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BH-14's gate: a form whose output is a framework type — a {@link JvmType} over
 * {@link UserInput} — checkpoints and restores without the serializer's cast crashing,
 * and a dynamic type keeps round-tripping unchanged.
 */
class FormAwaitableFrameworkTypeCheckpointTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Test
	void aFrameworkTypedFormCheckpointsAndRestoresWithoutACastCrash() {
		FormAwaitable awaitable = new FormAwaitable(new JvmType(UserInput.class), "input", "User input");

		SerializedBlackboardValue serialized = new FormAwaitableSerializer().serialize(awaitable,
				new BlackboardEntrySerializationContext());
		assertThat(serialized.getTypeName()).isEqualTo(FormAwaitableSerializer.MARKER);
		assertThat(new FormAwaitableSerializer().supportsDeserialization(serialized)).isTrue();

		FormAwaitable restored = (FormAwaitable) new FormAwaitableSerializer().deserialize(serialized,
				new BlackboardEntryDeserializationContext());
		DomainType type = restored.getType();
		assertThat(type).isInstanceOf(JvmType.class);
		assertThat(type.getName()).isEqualTo(UserInput.class.getName());
		assertThat(restored.getBindingName()).isEqualTo("input");
		assertThat(restored.getPayload().getTitle()).isEqualTo("User input");
		assertThat(restored.getId()).isEqualTo(awaitable.getId());
		assertThat(restored.getTimestamp()).isEqualTo(awaitable.getTimestamp());
		// The rebuilt form carries the same property controls as the parked one.
		assertThat(propertyControlIds(restored.getPayload())).isEqualTo(propertyControlIds(awaitable.getPayload()));
	}

	@Test
	void theFrameworkTypeIsCarriedAsItsClassNameInThePayload() {
		FormAwaitable awaitable = new FormAwaitable(new JvmType(UserInput.class), "input", "User input");

		byte[] payload = new FormAwaitableSerializer().serialize(awaitable, new BlackboardEntrySerializationContext())
			.getPayload();

		JsonNode dto = MAPPER.readTree(payload);
		assertThat(dto.get("className").asString()).isEqualTo(UserInput.class.getName());
		assertThat(dto.get("typeName").asString()).isEqualTo(UserInput.class.getName());
		// A framework type's properties live on the class, so they are not serialized.
		assertThat(dto.get("properties")).isEmpty();
	}

	@Test
	void aDynamicTypeFormStillRoundTrips() {
		DynamicType type = new DynamicType("SetpointApproval", "The setpoints the operator approved",
				List.of(new ValuePropertyDefinition("targetTemperature", "number"),
						new ValuePropertyDefinition("mode", "string")),
				List.of(), true);
		FormAwaitable awaitable = new FormAwaitable(type, "setpoints", "Approve the setpoints");

		SerializedBlackboardValue serialized = new FormAwaitableSerializer().serialize(awaitable,
				new BlackboardEntrySerializationContext());
		FormAwaitable restored = (FormAwaitable) new FormAwaitableSerializer().deserialize(serialized,
				new BlackboardEntryDeserializationContext());

		assertThat(restored.getType()).isEqualTo(type);
		assertThat(propertyControlIds(restored.getPayload())).containsExactly("targetTemperature", "mode");
	}

	// The submit button's id regenerates on restore, so the property controls are
	// compared on their own.
	private static List<String> propertyControlIds(Form form) {
		return form.getControls()
			.stream()
			.filter((control) -> !(control instanceof Button))
			.map(Control::getId)
			.toList();
	}

}
