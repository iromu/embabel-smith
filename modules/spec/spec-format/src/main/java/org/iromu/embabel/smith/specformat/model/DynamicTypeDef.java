/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(Include.NON_NULL)
/**
 * A pure-data intermediate type — the agent spec's view of an Embabel
 * {@code DynamicType}.
 *
 * @author Ivan Rodriguez
 */

public record DynamicTypeDef(@JsonProperty("name") String name, @JsonProperty("description") String description,
		@JsonProperty("ownProperties") List<PropertyDef> ownProperties, @JsonProperty("parents") List<String> parents,
		@JsonProperty("creationPermitted") Boolean creationPermitted) {

	public DynamicTypeDef {
		ownProperties = (ownProperties != null) ? List.copyOf(ownProperties) : List.of();
		parents = (parents != null) ? List.copyOf(parents) : List.of();
	}

	public boolean isCreationPermitted() {
		return this.creationPermitted == null || this.creationPermitted;
	}

	public boolean hasProperty(String propertyName) {
		return this.ownProperties.stream().anyMatch((p) -> propertyName.equals(p.name()));
	}
}
