/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.skill;

/**
 * The save-a-skill-file request: one file's path within the spec and its new text. The
 * path must stay inside the spec's {@code skills/} folder; anything else is refused.
 *
 * @param path the file's path within the spec, e.g. {@code skills/repo-map/SKILL.md}.
 * @param content the file's new text.
 * @author Ivan Rodriguez
 */
public record SaveSkillFileRequest(String path, String content) {

}
