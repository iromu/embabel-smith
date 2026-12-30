/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage.entity;

import java.io.Serializable;
import java.util.Objects;

/**
 * The composite primary key of a stored spec file: the spec name plus the file's path
 * within the spec. The store assigns it, so the class carries the no-arg constructor and
 * the accessors Hibernate uses to materialize it.
 *
 * @author Ivan Rodriguez
 */
public class AgentSpecFileEntityId implements Serializable {

	private static final long serialVersionUID = 1L;

	private String specName;

	private String path;

	public AgentSpecFileEntityId() {
	}

	public AgentSpecFileEntityId(String specName, String path) {
		this.specName = specName;
		this.path = path;
	}

	public String getSpecName() {
		return this.specName;
	}

	public void setSpecName(String specName) {
		this.specName = specName;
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
		AgentSpecFileEntityId other = (AgentSpecFileEntityId) obj;
		return Objects.equals(this.specName, other.specName) && Objects.equals(this.path, other.path);
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.specName, this.path);
	}

}
