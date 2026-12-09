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
 * One file a pack carries in its {@code skills/} folder, stored beside the pack so the
 * studio can show and edit the skill's {@code SKILL.md}, its other markdown documents and
 * its JavaScript scripts. The stored agent-spec aggregate carries only the skill's name
 * (a step's {@code references} entry), so the files themselves live here, keyed by
 * {@code (pack name, path within the pack)}. The path is relative and slash-separated,
 * e.g. {@code skills/repo-map/SKILL.md}.
 *
 * <p>
 * The column types are portable, as on {@link PackEntity}: the content uses
 * {@link SqlTypes#LONGVARCHAR} rather than {@code @Lob} for the same reason, and the key
 * columns are plain VARCHAR. {@code hbm2ddl.auto = update} creates the table on bind.
 *
 * @author Ivan Rodriguez
 */
@Entity
@Table(name = "pack_files")
@IdClass(PackFileEntityId.class)
public class PackFileEntity {

	@Id
	@Column(name = "pack_name")
	private String packName;

	@Id
	@Column(name = "file_path")
	private String path;

	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	@Column(name = "content")
	private String content;

	@Column(name = "updated_at")
	private Instant updatedAt;

	public String getPackName() {
		return this.packName;
	}

	public void setPackName(String packName) {
		this.packName = packName;
	}

	public String getPath() {
		return this.path;
	}

	public void setPath(String path) {
		this.path = path;
	}

	public String getContent() {
		return this.content;
	}

	public void setContent(String content) {
		this.content = content;
	}

	public Instant getUpdatedAt() {
		return this.updatedAt;
	}

	public void setUpdatedAt(Instant updatedAt) {
		this.updatedAt = updatedAt;
	}

}
