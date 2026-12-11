/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

/**
 * A saved agents-pack's listing entry: its name, how many member agents it holds, and
 * when it was saved (ISO-8601).
 *
 * @param name the saved agents-pack name.
 * @param agentCount the number of member agents.
 * @param savedAt when the agents-pack was saved (ISO-8601).
 * @author Ivan Rodriguez
 */
public record StoredAgentsPackInfo(String name, int agentCount, String savedAt) {
}
