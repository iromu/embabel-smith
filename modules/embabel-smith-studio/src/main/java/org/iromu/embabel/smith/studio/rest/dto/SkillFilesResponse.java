/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

import java.util.List;

public record SkillFilesResponse(boolean ok, List<SkillFileDto> files, String error) {

	public static SkillFilesResponse of(List<SkillFileDto> files) {
		return new SkillFilesResponse(true, files, null);
	}

	public static SkillFilesResponse failed(String message) {
		return new SkillFilesResponse(false, List.of(), message);
	}
}
