/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.iromu.embabel.smith.specformat.model.McpServerDeclaration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.core.env.Environment;

/**
 * Expands the {@code ${VAR}} and {@code ${VAR:-default}} references a spec's MCP
 * declaration carries, resolved against the boot's {@link Environment} — OS environment
 * variables and Spring properties alike — so a declaration carries a secret or a
 * per-environment endpoint without carrying the value. An unset reference goes as written
 * and is warned about when it carries no default; an empty value counts as set; the
 * Spring {@code ${VAR:default}} spelling reads the same.
 *
 * @author Ivan Rodriguez
 */
final class McpDeclarationExpander {

	private static final Logger log = LoggerFactory.getLogger(McpDeclarationExpander.class);

	private static final Pattern REFERENCE = Pattern.compile("\\$\\{([^}]+)}");

	private final Environment environment;

	McpDeclarationExpander(Environment environment) {
		this.environment = environment;
	}

	McpServerDeclaration expand(McpServerDeclaration server) {
		return new McpServerDeclaration(server.type(), expand(server.command()),
				server.args().stream().map(this::expand).toList(), expandValues(server.env()), expand(server.url()),
				expandValues(server.headers()), server.enabled());
	}

	private String expand(String value) {
		if ((value == null) || !value.contains("${")) {
			return value;
		}
		var matcher = REFERENCE.matcher(value);
		var expanded = new StringBuffer();
		while (matcher.find()) {
			matcher.appendReplacement(expanded, Matcher.quoteReplacement(resolve(matcher.group(1), matcher.group())));
		}
		return matcher.appendTail(expanded).toString();
	}

	private Map<String, String> expandValues(Map<String, String> values) {
		var expanded = new LinkedHashMap<String, String>();
		values.forEach((key, value) -> expanded.put(key, expand(value)));
		return expanded;
	}

	private String resolve(String reference, String asWritten) {
		var separator = reference.indexOf(':');
		var name = (separator >= 0) ? reference.substring(0, separator) : reference;
		var fallback = (separator >= 0) ? reference.substring(separator + 1) : null;
		if ((fallback != null) && fallback.startsWith("-")) {
			fallback = fallback.substring(1);
		}
		var resolved = this.environment.getProperty(name);
		if (resolved != null) {
			return resolved;
		}
		if (fallback != null) {
			return fallback;
		}
		log.warn("MCP declaration references {} which the environment does not resolve; the reference goes as written",
				asWritten);
		return asWritten;
	}

}
