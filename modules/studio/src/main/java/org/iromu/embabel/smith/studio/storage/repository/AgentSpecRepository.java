/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage.repository;

import org.iromu.embabel.smith.studio.storage.entity.AgentSpecEntity;
import org.iromu.embabel.smith.studio.storage.entity.AgentSpecEntityId;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentSpecRepository extends JpaRepository<AgentSpecEntity, AgentSpecEntityId> {

}
