/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

public record BuildRequest(String description, String outputSource, Integer maxRefine, Boolean overwrite, Boolean push,
		String model) {
}
