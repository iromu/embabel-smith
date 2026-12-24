/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.hitl;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.embabel.agent.core.DynamicType;
import com.embabel.agent.core.ValuePropertyDefinition;
import com.embabel.agent.core.persistence.BlackboardEntryDeserializationContext;
import com.embabel.agent.core.persistence.BlackboardEntrySerializationContext;
import com.embabel.agent.core.persistence.BlackboardEntrySerializer;
import com.embabel.agent.core.persistence.SerializedBlackboardValue;
import tools.jackson.databind.ObjectMapper;

/**
 * The blackboard entry serializer for DynamicFormAwaitable: the sanctioned extension
 * point the persistent repository exposes (blackboardEntrySerializers), because the
 * Jackson fallback records the JVM class name and cannot reconstruct an awaitable — its
 * constructors take platform types Jackson cannot invent. The payload is a plain DTO of
 * the type's declarations, the binding, the form title and the identity; restore rebuilds
 * the form deterministically from the declarations.
 *
 * @author Ivan Rodriguez
 */
public class AwaitableSerializer implements BlackboardEntrySerializer {

	public static final String MARKER = "poc-31-dynamic-form-awaitable";

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Override
	public boolean supportsSerialization(Object value) {
		return value instanceof DynamicFormAwaitable;
	}

	@Override
	public SerializedBlackboardValue serialize(Object value, BlackboardEntrySerializationContext context) {
		DynamicFormAwaitable awaitable = (DynamicFormAwaitable) value;
		DynamicType type = (DynamicType) awaitable.getType();
		List<PropertyDto> properties = type.getProperties()
			.stream()
			.filter((property) -> property instanceof ValuePropertyDefinition)
			.map((property) -> new PropertyDto(property.getName(), ((ValuePropertyDefinition) property).getType()))
			.toList();
		AwaitableDto dto = new AwaitableDto(type.getName(), type.getDescription(), properties,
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
		DynamicType type = new DynamicType(dto.typeName(), dto.description(),
				dto.properties()
					.stream()
					.map((property) -> new ValuePropertyDefinition(property.name(), property.type()))
					.toList(),
				List.of(), true);
		return DynamicFormAwaitable.restore(type, dto.bindingName(), dto.title(), dto.id(),
				Instant.parse(dto.timestamp()));
	}

	record AwaitableDto(String typeName, String description, List<PropertyDto> properties, String bindingName,
			String title, String id, String timestamp, boolean persistent) {
	}

	record PropertyDto(String name, String type) {
	}

}
