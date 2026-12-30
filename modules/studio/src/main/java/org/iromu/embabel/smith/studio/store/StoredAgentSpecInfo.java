/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

/**
 * A saved spec's listing entry: its name, the goal it exports, its step count, and when
 * it was saved (ISO-8601).
 *
 * @param name the saved spec name.
 * @param goal the goal the spec exports.
 * @param steps the step count.
 * @param savedAt when the spec was saved (ISO-8601).
 * @author Ivan Rodriguez
 */
public record StoredAgentSpecInfo(String name, String goal, int steps, String savedAt) {
}
