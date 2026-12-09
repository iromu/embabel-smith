/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.util.Map;

/**
 * The body a host posts when a surface dispatches an action: its message and resolved
 * context become the input of a new run, and the goal and planner travel under the
 * metadata keys the A2A handler already reads, so a source exporting several goals can
 * name the one to run.
 *
 * @param userMessage the action's message, or {@code null} when the action declares none
 * @param context the action's resolved context, binding name to value
 * @param metadata the goal and planner keys, or {@code null} to fall back to the source's
 * goal rule
 * @author Ivan Rodriguez
 */
public record ActionRequest(String userMessage, Map<String, String> context, Map<String, String> metadata) {
}
