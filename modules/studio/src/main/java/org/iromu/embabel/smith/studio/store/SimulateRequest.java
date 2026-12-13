/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import org.iromu.embabel.smith.specformat.model.AgentSpec;

public record SimulateRequest(AgentSpec pack, String input, String model) {
}
