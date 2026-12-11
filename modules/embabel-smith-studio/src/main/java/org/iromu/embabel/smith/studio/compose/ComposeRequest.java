/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

import org.iromu.embabel.smith.common.model.AgentSpec;

public record ComposeRequest(String source, AgentSpec pack, Boolean overwrite, Boolean push) {
}
