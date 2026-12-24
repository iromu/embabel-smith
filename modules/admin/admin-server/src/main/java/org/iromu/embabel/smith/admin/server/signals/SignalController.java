/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.signals;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The fleet's failure signals: what failed or was refused across the registered runtimes,
 * newest first.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class SignalController {

	private final FleetSignalService signals;

	public SignalController(FleetSignalService signals) {
		this.signals = signals;
	}

	@GetMapping("/api/admin/signals")
	public List<SignalView> signals() {
		return this.signals.signals();
	}

}
