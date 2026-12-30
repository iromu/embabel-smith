/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import org.iromu.embabel.smith.specformat.model.AgentSpec;

/**
 * The save-a-spec request: the {@link AgentSpec} to persist to the durable store.
 *
 * @param spec the agent spec to persist.
 * @author Ivan Rodriguez
 */
public record SaveAgentSpecRequest(AgentSpec spec) {
}
