/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.a2ui;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// The runtime's layout as a document: the property names the built-in chat or points at one
// with a file:/classpath: URI, and the surface serves it. A document that will not load or
// validate never blanks the page — it falls back to the built-in chat, which always answers.
public final class LayoutDocuments {

	private static final Logger LOG = LoggerFactory.getLogger(LayoutDocuments.class);

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final String BUILTIN_CHAT = "a2ui/layouts/chat.json";

	private final String layoutSpec;

	// Only a successful resolution is cached, and never in the constructor: see
	// document().
	private volatile ArrayNode cached;

	public LayoutDocuments(String layoutSpec) {
		this.layoutSpec = layoutSpec;
	}

	public ArrayNode document() {
		ArrayNode resolved = this.cached;
		if (resolved != null) {
			return resolved;
		}
		resolved = resolve();
		this.cached = resolved;
		return resolved;
	}

	private ArrayNode resolve() {
		String spec = (this.layoutSpec != null) ? this.layoutSpec.trim() : "";
		if (spec.startsWith("file:") || spec.startsWith("classpath:")) {
			try {
				return parse(load(spec));
			}
			catch (IOException | RuntimeException ex) {
				LOG.warn("Layout '{}' could not be loaded ({}); serving the built-in chat instead", spec,
						ex.getMessage());
			}
		}
		return builtin();
	}

	// The document is the emitter's own wire shape, so it passes the emitter's own gate:
	// every component it names must be in the approved catalog.
	private ArrayNode parse(String content) throws IOException {
		JsonNode parsed = MAPPER.readTree(content);
		if (!parsed.isArray()) {
			throw new IOException("the layout document is not a JSON array of operations");
		}
		ArrayNode messages = (ArrayNode) parsed;
		A2uiEmitter.assertComponentsApproved(messages);
		return messages;
	}

	private String load(String spec) throws IOException {
		if (spec.startsWith("file:")) {
			return Files.readString(Path.of(spec.substring("file:".length())));
		}
		return readResource(spec.substring("classpath:".length()));
	}

	private ArrayNode builtin() {
		try {
			return parse(readResource(BUILTIN_CHAT));
		}
		catch (IOException ex) {
			throw new IllegalStateException("the built-in chat layout could not be read", ex);
		}
	}

	private static String readResource(String path) throws IOException {
		try (InputStream stream = LayoutDocuments.class.getClassLoader().getResourceAsStream(path)) {
			if (stream == null) {
				throw new IOException("resource '" + path + "' was not found");
			}
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

}
