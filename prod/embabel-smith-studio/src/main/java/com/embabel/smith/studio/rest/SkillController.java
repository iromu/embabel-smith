/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.rest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.support.LoadedSkill;
import com.embabel.smith.builder.skill.PublishedSkillHost;
import com.embabel.smith.studio.rest.dto.SkillInfo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The published-skill surface (change: smith-skills-in-studio): lists the skills sitting
 * in a directory of published skills so the canvas can offer them alongside stored packs.
 * Offline — no model call, and no skill logic here: what loads from disk is decided by
 * the builder's {@link PublishedSkillHost}, so this reports the same set its own reader
 * sees rather than a second parse of {@code SKILL.md}.
 *
 * <p>
 * An unset or absent directory is an empty list rather than an error: the studio has no
 * default place it publishes to, so "nothing configured" is the ordinary state and not a
 * failure to report.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class SkillController {

	private final Path publishedRoot;

	public SkillController(@Value("${smith.studio.skills-dir:}") String skillsDir) {
		this.publishedRoot = (skillsDir == null || skillsDir.isBlank()) ? null : expandHome(skillsDir.trim());
	}

	@GetMapping("/api/skills")
	public List<SkillInfo> listSkills() {
		if (this.publishedRoot == null || !Files.isDirectory(this.publishedRoot)) {
			return List.of();
		}
		Skills skills = new PublishedSkillHost(this.publishedRoot).skills();
		return skills.getSkills().stream().map(SkillController::toInfo).toList();
	}

	private static SkillInfo toInfo(LoadedSkill skill) {
		return new SkillInfo(skill.getName(), skill.getDescription(), skill.getScripts().size());
	}

	private static Path expandHome(String path) {
		if (path.equals("~")) {
			return Path.of(System.getProperty("user.home"));
		}
		if (path.startsWith("~/")) {
			return Path.of(System.getProperty("user.home"), path.substring(2));
		}
		return Path.of(path);
	}

}
