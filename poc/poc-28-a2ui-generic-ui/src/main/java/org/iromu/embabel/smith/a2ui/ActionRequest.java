/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.util.Map;

/**
 * The body a host posts when a surface dispatches an action: the action's name and its
 * context with every binding already resolved to a value. This is the shape
 * {@link A2uiEmitter#followUpFrom} takes, so the controller hands it straight through.
 *
 * @param action the dispatched action's name
 * @param context the action's resolved context, binding name to value
 * @author Ivan Rodriguez
 */
public record ActionRequest(String action, Map<String, String> context) {
}
