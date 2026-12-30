/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.skill;

/**
 * One file a spec carries in its {@code skills/} folder, as the studio serves it for
 * editing: the path within the spec and the file's text.
 *
 * @param path the file's path within the spec, e.g. {@code skills/repo-map/SKILL.md}.
 * @param content the file's text.
 * @author Ivan Rodriguez
 */
public record SkillFileDto(String path, String content) {

}
