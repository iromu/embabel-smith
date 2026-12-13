/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage.repository;

import org.iromu.embabel.smith.studio.storage.entity.AgentsPackEntity;
import org.iromu.embabel.smith.studio.storage.entity.AgentsPackEntityId;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentsPackRepository extends JpaRepository<AgentsPackEntity, AgentsPackEntityId> {

}
