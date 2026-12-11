/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage.entity;

import java.io.Serializable;
import java.util.Objects;

/**
 * The composite primary key of a stored pack file: the pack name plus the file's path
 * within the pack. The store assigns it, so the class carries the no-arg constructor and
 * the accessors Hibernate uses to materialize it.
 *
 * @author Ivan Rodriguez
 */
public class PackFileEntityId implements Serializable {

	private static final long serialVersionUID = 1L;

	private String packName;

	private String path;

	public PackFileEntityId() {
	}

	public PackFileEntityId(String packName, String path) {
		this.packName = packName;
		this.path = path;
	}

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

	@Override
	public boolean equals(Object obj) {
		if (this == obj) {
			return true;
		}
		if ((obj == null) || (getClass() != obj.getClass())) {
			return false;
		}
		PackFileEntityId other = (PackFileEntityId) obj;
		return Objects.equals(this.packName, other.packName) && Objects.equals(this.path, other.path);
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.packName, this.path);
	}

}
