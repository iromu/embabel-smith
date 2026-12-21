/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.settings;

/**
 * What the storage is bound to right now: the mode ("unbound", "external" or
 * "fallback-h2"), the bound endpoint's URL, and the configured endpoint's failure when
 * the H2 fallback is what answered.
 */
public record StorageStatusResponse(String mode, String endpoint, String error) {
}
