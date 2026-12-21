/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.web;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Answers a switched-off platform endpoint with the server's own 404, before its handler
 * runs — the same answer an unmapped path gets, so a caller cannot tell a switched-off
 * endpoint from one the boot never registered. The library's controllers carry no switch
 * of their own on the introspection paths, so the gate is request-level: the mappings
 * stay registered and the switch decides what reaches them.
 *
 * @author Ivan Rodriguez
 */
public class PlatformEndpointsGate implements HandlerInterceptor {

	private final PlatformEndpointsProperties properties;

	public PlatformEndpointsGate(PlatformEndpointsProperties properties) {
		this.properties = properties;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
			throws IOException {
		if (this.properties.allows(pathOf(request))) {
			return true;
		}
		response.sendError(HttpServletResponse.SC_NOT_FOUND);
		return false;
	}

	private static String pathOf(HttpServletRequest request) {
		String uri = request.getRequestURI();
		String context = request.getContextPath();
		return ((context != null) && !context.isEmpty() && uri.startsWith(context)) ? uri.substring(context.length())
				: uri;
	}

}
