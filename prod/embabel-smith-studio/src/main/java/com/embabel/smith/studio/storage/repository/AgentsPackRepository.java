/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.storage.repository;

import com.embabel.smith.studio.storage.entity.AgentsPackEntity;
import com.embabel.smith.studio.storage.entity.AgentsPackEntityId;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data JPA repository for saved agents-packs. Not a Spring-managed bean: the
 * storage context creates the proxy programmatically per binding so the endpoint can be
 * hot-swapped.
 *
 * <p>
 * It declares no finders, and the key is the composite {@code (name, version)}
 * {@link AgentsPackEntityId}, so a read by bare name cannot go through {@code findById}.
 * Resolving a name to its highest version is done in the store over fetched rows, for the
 * same reason as {@link PackRepository}: the ANTLR query parser is shadowed on this
 * classpath by an older copy bundled in a transitive Kotlin compiler jar.
 *
 * @author Ivan Rodriguez
 */
public interface AgentsPackRepository extends JpaRepository<AgentsPackEntity, AgentsPackEntityId> {

}
