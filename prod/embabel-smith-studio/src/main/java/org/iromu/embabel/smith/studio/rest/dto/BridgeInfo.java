/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

import java.util.List;

public record BridgeInfo(String name, String baseUrl, String urlProbed, boolean reachable, String reason,
		List<ActionInfo> actions) {
}
