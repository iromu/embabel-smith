/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

import java.util.Map;

public record DiscoverResponse(String sourceType, String location, Map<String, String> docs, String error) {

	public static DiscoverResponse of(String sourceType, String location, Map<String, String> docs) {
		return new DiscoverResponse(sourceType, location, docs, null);
	}

	public static DiscoverResponse failed(String message) {
		return new DiscoverResponse(null, null, null, message);
	}
}
