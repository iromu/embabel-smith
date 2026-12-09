/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.rest.dto;

import java.util.List;

/**
 * The skill-files response: every file a stored pack carries in its {@code skills/}
 * folders, or a structured error when the pack is unknown. An empty {@code files} list
 * means the pack carries no stored skill files — it was imported without a
 * {@code skills/} folder, or none was captured.
 *
 * @param ok whether the pack's files were read.
 * @param files the pack's skill files, path-ordered (empty on failure).
 * @param error the structured error (null on success).
 * @author Ivan Rodriguez
 */
public record SkillFilesResponse(boolean ok, List<SkillFileDto> files, String error) {

	public static SkillFilesResponse of(List<SkillFileDto> files) {
		return new SkillFilesResponse(true, files, null);
	}

	public static SkillFilesResponse failed(String message) {
		return new SkillFilesResponse(false, List.of(), message);
	}
}
