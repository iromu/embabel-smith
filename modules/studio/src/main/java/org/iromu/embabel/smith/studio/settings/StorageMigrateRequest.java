/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.settings;

/** The target endpoint a storage migration copies the bound database into. */
public record StorageMigrateRequest(String url, String user, String password) {
}
