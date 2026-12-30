/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage.repository;

import org.iromu.embabel.smith.studio.storage.entity.AgentSpecFileEntity;
import org.iromu.embabel.smith.studio.storage.entity.AgentSpecFileEntityId;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentSpecFileRepository extends JpaRepository<AgentSpecFileEntity, AgentSpecFileEntityId> {

}
