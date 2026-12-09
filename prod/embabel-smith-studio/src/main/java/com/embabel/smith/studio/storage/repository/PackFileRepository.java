/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.storage.repository;

import com.embabel.smith.studio.storage.entity.PackFileEntity;
import com.embabel.smith.studio.storage.entity.PackFileEntityId;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data JPA repository for the files a pack carries in its {@code skills/} folder.
 * Not a Spring-managed bean: the storage context creates the proxy programmatically per
 * binding so the endpoint can be hot-swapped.
 *
 * <p>
 * It declares no finders, for the same reason as {@link PackRepository}: the ANTLR query
 * parser a derived query would need is shadowed on this classpath, so reads by pack name
 * are done in the store over fetched rows.
 *
 * @author Ivan Rodriguez
 */
public interface PackFileRepository extends JpaRepository<PackFileEntity, PackFileEntityId> {

}
