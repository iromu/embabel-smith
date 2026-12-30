/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

/**
 * The import-a-spec response (change: smith-studio-postgres-storage): the stored spec
 * name on success, or a structured error when the path is not a valid agent-spec
 * directory (nothing is stored in that case).
 *
 * @param ok whether the spec was imported.
 * @param name the stored spec name on success.
 * @param error the structured error (null on success).
 * @author Ivan Rodriguez
 */
public record ImportAgentSpecResponse(boolean ok, String name, String error) {

	public static ImportAgentSpecResponse of(String name) {
		return new ImportAgentSpecResponse(true, name, null);
	}

	public static ImportAgentSpecResponse failed(String message) {
		return new ImportAgentSpecResponse(false, null, message);
	}
}
