/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.web;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The switches over the endpoints {@code embabel-agent-starter-webmvc} registers, in the
 * shape Spring Boot gives its management endpoints: one switch for the whole family and
 * one per introspection path, each defaulting to on so a boot that states nothing serves
 * exactly what it served before. The process trio keeps the library's own
 * {@code embabel.agent.platform.rest.process-*-enabled} switches; this key set adds the
 * family-wide switch they lack and the per-path switches introspection never had.
 *
 * @author Ivan Rodriguez
 */
@ConfigurationProperties(prefix = "embabel-smith.platform-endpoints")
public record PlatformEndpointsProperties(Boolean enabled, PlatformInfo platformInfo) {

	private static final String INTROSPECTION = "/api/v1/platform-info";

	private static final String PROCESS = "/api/v1/process/";

	private static final String EVENTS = "/events/process/";

	/**
	 * Whether the gate lets a request through. A path the gate does not govern — anything
	 * outside the starter's own endpoints — is always allowed; the gate answers nothing
	 * but the paths it is asked about.
	 * @param path the request path with the context path stripped
	 * @return true when the request reaches its handler, false when the gate answers 404
	 */
	public boolean allows(String path) {
		if (path == null || !governs(path)) {
			return true;
		}
		if ((this.enabled != null) && !this.enabled) {
			return false;
		}
		return allowsIntrospection(path);
	}

	private boolean governs(String path) {
		return path.equals(INTROSPECTION) || path.startsWith(INTROSPECTION + "/") || path.startsWith(PROCESS)
				|| path.startsWith(EVENTS);
	}

	private boolean allowsIntrospection(String path) {
		if (!path.startsWith(INTROSPECTION + "/") && !path.equals(INTROSPECTION)) {
			return true;
		}
		PlatformInfo info = this.platformInfo;
		if (info == null) {
			return true;
		}
		Boolean individual = switch (path.equals(INTROSPECTION) ? "" : path.substring(INTROSPECTION.length())) {
			case "" -> info.summary;
			case "/agents" -> info.agents;
			case "/goals" -> info.goals;
			case "/actions" -> info.actions;
			case "/conditions" -> info.conditions;
			case "/models" -> info.models;
			case "/tool-groups" -> info.toolGroups;
			default -> null;
		};
		if (individual != null) {
			return individual;
		}
		return (info.enabled == null) || info.enabled;
	}

	/**
	 * The introspection family's switches: the family default {@code enabled} and one per
	 * path, a stated path value outranking the default. The surface README documents
	 * each.
	 */
	public record PlatformInfo(Boolean enabled, Boolean summary, Boolean agents, Boolean goals, Boolean actions,
			Boolean conditions, Boolean models, Boolean toolGroups) {
	}

}
