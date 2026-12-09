/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

/**
 * Hands the emitter's live output to the headless renderer tests. The Java tests write
 * the fixtures here during the build and the frontend's vitest tests read them, so the JS
 * side always consumes what the emitter produced on this run rather than a committed copy
 * that can drift from it.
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
