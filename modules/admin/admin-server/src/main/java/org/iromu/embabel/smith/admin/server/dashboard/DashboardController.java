/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.dashboard;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The fleet's agent dashboard: the agents every registered runtime serves, with their
 * live run counts and the fleet totals heading them.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class DashboardController {

	private final DashboardService dashboard;

	public DashboardController(DashboardService dashboard) {
		this.dashboard = dashboard;
	}

	@GetMapping("/api/admin/dashboard")
	public DashboardView fleet() {
		return this.dashboard.dashboard();
	}

}
