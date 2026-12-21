/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import org.iromu.embabel.smith.specformat.model.AgentsPack;

/**
 * The save-an-agents-pack request: the {@link AgentsPack} to persist to the durable
 * store.
 *
 * @param pack the agents-pack to persist.
 * @author Ivan Rodriguez
 */
public record SaveAgentsPackRequest(AgentsPack pack) {
}
