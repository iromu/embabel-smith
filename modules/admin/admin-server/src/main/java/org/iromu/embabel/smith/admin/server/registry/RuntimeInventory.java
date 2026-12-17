/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.registry;

import java.util.List;

/**
 * What a reachable runtime serves, from its last successful probe: the platform name and
 * the served inventories.
 *
 * @author Ivan Rodriguez
 */
public record RuntimeInventory(String name, List<String> goals, List<String> actions, List<String> models,
		List<String> toolGroups, List<String> skills) {

}
