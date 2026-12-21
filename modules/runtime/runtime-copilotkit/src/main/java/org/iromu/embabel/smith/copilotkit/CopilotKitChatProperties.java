/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.copilotkit;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

// The chat surface's own settings, under the surface's key set: the sentences the
// welcome screen greets with, one random pick per page load.
@ConfigurationProperties(prefix = "embabel-smith.copilotkit")
public record CopilotKitChatProperties(List<String> greetings) {
}
