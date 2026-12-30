/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.DynamicType;
import com.embabel.agent.core.JvmType;
import com.embabel.agent.core.ValuePropertyDefinition;
import com.embabel.agent.core.persistence.AgentProcessPersistenceException;
import com.embabel.agent.core.persistence.BlackboardEntryDeserializationContext;
import com.embabel.agent.core.persistence.BlackboardEntrySerializationContext;
import com.embabel.agent.core.persistence.BlackboardEntrySerializer;
import com.embabel.agent.core.persistence.SerializedBlackboardValue;
import tools.jackson.databind.ObjectMapper;

/**
 * The blackboard entry serializer for {@link FormAwaitable}: the sanctioned extension
 * point the persistent repository exposes, because the Jackson fallback records the JVM
 * class name and cannot reconstruct an awaitable — its constructors take platform types
 * Jackson cannot invent. The payload is a plain DTO of the type's declarations, the
 * binding, the form title and the identity; a dynamic type carries its property
 * declarations, a framework type only its class name.
 *
 * @author Ivan Rodriguez
 */
public class FormAwaitableSerializer implements BlackboardEntrySerializer {

	public static final String MARKER = "embabel-smith-form-awaitable";

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Override
	public boolean supportsSerialization(Object value) {
		return value instanceof FormAwaitable;
	}

	@Override
	public SerializedBlackboardValue serialize(Object value, BlackboardEntrySerializationContext context) {
		FormAwaitable awaitable = (FormAwaitable) value;
		DomainType type = awaitable.getType();
		String className = null;
		List<PropertyDto> properties = List.of();
		if (type instanceof DynamicType dynamicType) {
			properties = dynamicType.getProperties()
				.stream()
				.filter((property) -> property instanceof ValuePropertyDefinition)
				.map((property) -> new PropertyDto(property.getName(), ((ValuePropertyDefinition) property).getType()))
				.toList();
		}
		else if (type instanceof JvmType jvmType) {
			// A framework type's declarations live on its class: the class name is the
			// whole representation, and restore rebuilds the properties by reflection.
			className = jvmType.getClassName();
		}
		else {
			throw new AgentProcessPersistenceException("Form output type " + type.getClass().getName()
					+ " cannot be checkpointed: form outputs must be a DynamicType or a JvmType", null);
		}
		AwaitableDto dto = new AwaitableDto(type.getName(), type.getDescription(), className, properties,
				awaitable.getBindingName(), awaitable.getPayload().getTitle(), awaitable.getId(),
				awaitable.getTimestamp().toString(), awaitable.persistent());
		return new SerializedBlackboardValue(MARKER, "application/json", MAPPER.writeValueAsBytes(dto), Map.of());
	}

	@Override
	public boolean supportsDeserialization(SerializedBlackboardValue value) {
		return MARKER.equals(value.getTypeName());
	}

	@Override
	public Object deserialize(SerializedBlackboardValue value, BlackboardEntryDeserializationContext context) {
		AwaitableDto dto = MAPPER.readValue(value.getPayload(), AwaitableDto.class);
		DomainType type;
		if (dto.className() != null) {
			type = new JvmType(dto.className());
		}
		else {
			type = new DynamicType(dto.typeName(), dto.description(),
					dto.properties()
						.stream()
						.map((property) -> new ValuePropertyDefinition(property.name(), property.type()))
						.toList(),
					List.of(), true);
		}
		return FormAwaitable.restore(type, dto.bindingName(), dto.title(), dto.id(), Instant.parse(dto.timestamp()));
	}

	record AwaitableDto(String typeName, String description, String className, List<PropertyDto> properties,
			String bindingName, String title, String id, String timestamp, boolean persistent) {
	}

	record PropertyDto(String name, String type) {
	}

}
