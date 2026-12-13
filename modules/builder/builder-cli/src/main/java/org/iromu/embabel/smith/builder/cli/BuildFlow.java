/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.cli;

import java.util.Arrays;
import java.util.stream.Collectors;

public enum BuildFlow {

	/**
	 * The shipped behaviour: the Java stages call the generator directly (the default).
	 */
	JAVA("java"),

	PACK("pack"),

	AGENTIC("agentic"),

	HARNESS("harness");

	private final String id;

	BuildFlow(String id) {
		this.id = id;
	}

	/**
	 * The user-facing name of the flow, as accepted by {@code --flow}.
	 * @return the flow id.
	 */
	public String id() {
		return this.id;
	}

	public static BuildFlow parse(String value) {
		for (BuildFlow flow : values()) {
			if (flow.id.equalsIgnoreCase(value) || flow.name().equalsIgnoreCase(value)) {
				return flow;
			}
		}
		throw new IllegalArgumentException("Unknown build flow '" + value + "': expected "
				+ Arrays.stream(values()).map(BuildFlow::id).collect(Collectors.joining(", ")));
	}

}
