/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.registry;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.client.AdminRunPusher;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The inbound self-registration: the push contract from the client, at the path the
 * client posts to.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class RegistrationController {

	private final RegistryService registry;

	public RegistrationController(RegistryService registry) {
		this.registry = registry;
	}

	// The registry refuses an id-less push as a client error: a 400 here, not a 500.
	@PostMapping(AdminRunPusher.PUSH_PATH)
	public RuntimeEntry register(@RequestBody AdminPushPayload payload) {
		try {
			return this.registry.registerSelf(payload);
		}
		catch (IllegalArgumentException ex) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
		}
	}

}
