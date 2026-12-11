/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

/**
 * The save-a-skill-file response: whether the file was stored, or the structured reason
 * it was refused — an unsafe path, an unknown pack, or a storage that is not configured.
 *
 * @param ok whether the file was stored.
 * @param error the structured error (null on success).
 * @author Ivan Rodriguez
 */
public record SaveSkillFileResponse(boolean ok, String error) {

	public static SaveSkillFileResponse of() {
		return new SaveSkillFileResponse(true, null);
	}

	public static SaveSkillFileResponse failed(String message) {
		return new SaveSkillFileResponse(false, message);
	}
}
