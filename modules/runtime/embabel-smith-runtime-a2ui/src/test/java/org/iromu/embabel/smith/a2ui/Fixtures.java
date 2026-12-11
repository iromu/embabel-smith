/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

/**
 * The frontend's tests read these fixtures, so they must be the emitter's live output,
 * never a committed copy.
 */
final class Fixtures {

	private static final JsonMapper MAPPER = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

	static final Path DIR = Path.of("target", "a2ui");

	private Fixtures() {
	}

	static Path write(String name, ArrayNode messages) throws IOException {
		Files.createDirectories(DIR);
		var path = DIR.resolve(name + ".json");
		Files.writeString(path, MAPPER.writeValueAsString(messages));
		return path;
	}

}
