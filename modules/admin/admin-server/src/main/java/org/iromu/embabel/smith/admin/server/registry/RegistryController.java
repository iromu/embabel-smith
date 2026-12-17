/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.registry;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The operator's registry surface: list, register by URL, remove. Self-registration
 * arrives separately at the client's push path.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class RegistryController {

	private final RegistryService registry;

	public RegistryController(RegistryService registry) {
		this.registry = registry;
	}

	@GetMapping("/api/admin/runtimes")
	public List<RuntimeEntry> runtimes() {
		return this.registry.list();
	}

	@PostMapping("/api/admin/runtimes")
	public RuntimeEntry register(@RequestBody ManualRegistration registration) {
		String url = registration.url();
		if ((url == null) || url.isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "url is required");
		}
		return this.registry.registerManual(url, registration.runtimeId());
	}

	@ResponseStatus(HttpStatus.NO_CONTENT)
	@DeleteMapping("/api/admin/runtimes/{identity}")
	public void remove(@PathVariable("identity") String identity) {
		this.registry.remove(identity);
	}

}
