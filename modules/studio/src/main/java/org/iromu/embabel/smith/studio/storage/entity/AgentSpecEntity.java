/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.iromu.embabel.smith.builder.publish.PublishableVersion;

@Entity
@Table(name = "specs")
@IdClass(AgentSpecEntityId.class)
public class AgentSpecEntity {

	/**
	 * The version stored for an artifact that declares none ({@code design.md} decision 2
	 * of publish-keeps-versions): refusing such a spec would make
	 * {@code embabel-smith build --target
	 * skill} unpublishable, because a SKILL.md carries no version the builder reads.
	 */
	public static final String DEFAULT_VERSION = PublishableVersion.DEFAULT;

	@Id
	@Column(name = "name")
	private String name;

	@Id
	@Column(name = "version")
	private String version;

	@Column(name = "goal")
	private String goal;

	@Column(name = "steps")
	private int steps;

	@Column(name = "saved_at")
	private Instant savedAt;

	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	@Column(name = "content")
	private String content;

	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getVersion() {
		return this.version;
	}

	public void setVersion(String version) {
		this.version = version;
	}

	public String getGoal() {
		return this.goal;
	}

	public void setGoal(String goal) {
		this.goal = goal;
	}

	public int getSteps() {
		return this.steps;
	}

	public void setSteps(int steps) {
		this.steps = steps;
	}

	public Instant getSavedAt() {
		return this.savedAt;
	}

	public void setSavedAt(Instant savedAt) {
		this.savedAt = savedAt;
	}

	public String getContent() {
		return this.content;
	}

	public void setContent(String content) {
		this.content = content;
	}

}
