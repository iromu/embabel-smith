/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.storage.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A saved agents-pack: the multi-agent unit — a {@code process.yml} manifest naming its
 * member agent-spec directories in run order, plus one subdirectory per agent. The full
 * {@link com.embabel.smith.common.model.AgentsPack} with its members embedded is stored
 * as a single serialized blob in {@code content}, so the aggregate is self-contained to
 * render; {@code (name, version)} is the primary key, and {@code agentCount}/{@code
 * savedAt} are denormalized so the listing does not have to parse every stored aggregate.
 *
 * <p>
 * Column types are portable (long VARCHAR, TIMESTAMP) so the same model drives both the
 * in-memory H2 test profile and the Postgres development database, for the same reasons
 * as {@link PackEntity}.
 *
 * @author Ivan Rodriguez
 */
@Entity
@Table(name = "agents_packs")
@IdClass(AgentsPackEntityId.class)
public class AgentsPackEntity {

	@Id
	@Column(name = "name")
	private String name;

	@Id
	@Column(name = "version")
	private String version;

	@Column(name = "agent_count")
	private int agentCount;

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

	public int getAgentCount() {
		return this.agentCount;
	}

	public void setAgentCount(int agentCount) {
		this.agentCount = agentCount;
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
