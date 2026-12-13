/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(Include.NON_NULL)
/**
 * A named, typed own-property of a {@link DynamicTypeDef}.
 *
 * @author Ivan Rodriguez
 */

public record PropertyDef(@JsonProperty("name") String name, @JsonProperty("type") String type,
		@JsonProperty("description") String description) {
}
