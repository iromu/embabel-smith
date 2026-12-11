/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

public record PackInfo(String name, String contentHash, String lifecycleState, Double baselinePassRate, boolean drift,
		String updatedAt) {
}
