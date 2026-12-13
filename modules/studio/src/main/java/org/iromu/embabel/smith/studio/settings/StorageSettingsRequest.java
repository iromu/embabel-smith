/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.settings;

public record StorageSettingsRequest(String url, String user, String password, String traceType, String traceUrl,
		String traceUser, String tracePassword) {
}
