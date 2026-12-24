/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import org.iromu.embabel.smith.specformat.io.Yaml;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;

// Only `state` is read as a string: a missing or unreadable sidecar means no declared state, never a default.
public final class LifecycleSidecar {

	/** The sidecar file name the builder writes inside a pack directory. */
	public static final String FILE_NAME = "lifecycle.yml";

	private static final String RETIRED = "RETIRED";

	private LifecycleSidecar() {
	}

	public static Optional<String> declaredState(Path packRoot) {
		Path sidecar = packRoot.resolve(FILE_NAME);
		if (!Files.isRegularFile(sidecar)) {
			return Optional.empty();
		}
		try {
			Map<String, Object> document = Yaml.mapper()
				.readValue(Files.readString(sidecar), new TypeReference<Map<String, Object>>() {
				});
			return (document != null && document.get("state") instanceof String state && !state.isBlank())
					? Optional.of(state) : Optional.empty();
		}
		catch (IOException | JacksonException ex) {
			// An unreadable sidecar is no state recorded, not a refusal to run.
			return Optional.empty();
		}
	}

	// Matched case-insensitively: the state is written as an enum name but authored as a
	// word.
	public static boolean retired(Path packRoot) {
		return declaredState(packRoot).filter(RETIRED::equalsIgnoreCase).isPresent();
	}

}
