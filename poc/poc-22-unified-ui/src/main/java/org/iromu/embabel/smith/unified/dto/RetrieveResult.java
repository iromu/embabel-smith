/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified.dto;

/**
 * One ranked retrieval hit.
 *
 * @author Ivan Rodriguez
 */
public record RetrieveResult(String name, String description, double score, String outputType, String state) {
}
