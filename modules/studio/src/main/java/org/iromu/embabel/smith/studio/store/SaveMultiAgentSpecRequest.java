/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

/**
 * The save-an-multi-agent-spec request: the {@link MultiAgentSpec} to persist to the
 * durable store.
 *
 * @param spec the multi-agent-spec to persist.
 * @author Ivan Rodriguez
 */
public record SaveMultiAgentSpecRequest(MultiAgentSpec spec) {
}
