/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.lifecycle;

public record LifecycleMetadata(String contentHash, double baselinePassRate, LifecycleState state, String updatedAt) {
}
