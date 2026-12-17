/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

/**
 * The generate request: a blueprint text, a docs {@code path}, or a repository
 * {@code url} — the same three sources the discover and extract steps take — plus the
 * technique and the model.
 */
public record GenerateRequest(String blueprint, String path, String url, String technique, String model) {
}
