/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

/**
 * A skill the studio can see on disk, as the canvas lists it.
 *
 * @param name the skill's declared name.
 * @param description the skill's declared description — the text saying when to use it.
 * @param scripts how many script files ship in the skill folder.
 * @author Ivan Rodriguez
 */
public record SkillInfo(String name, String description, int scripts) {

}
