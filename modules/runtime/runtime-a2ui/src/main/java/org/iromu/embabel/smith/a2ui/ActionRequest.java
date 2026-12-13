/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.util.Map;

// The metadata keys are the A2A handler's, so a source exporting several goals can name the one to run.
public record ActionRequest(String userMessage, Map<String, String> context, Map<String, String> metadata) {
}
