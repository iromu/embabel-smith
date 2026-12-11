/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

// The platform delivers arguments as the model wrote them; a bare payload and a bare
// quoted string were both seen in the wild, so both are tolerated.
public final class ToolArguments {

	private static final ObjectMapper JSON = new ObjectMapper();

	private ToolArguments() {
	}

	/**
	 * The string value of a named argument.
	 * @param arguments the raw tool-call arguments, possibly null
	 * @param parameter the argument name the tool's schema declares
	 * @return the value, blank when the call carried none
	 */
	public static String string(String arguments, String parameter) {
		String raw = (arguments != null) ? arguments.trim() : "";
		if (raw.startsWith("{")) {
			try {
				JsonNode named = JSON.readTree(raw).get(parameter);
				return (named != null) ? named.asText("").trim() : "";
			}
			catch (Exception ignored) {
				return "";
			}
		}
		return raw.replaceAll("^\"|\"$", "");
	}

	/**
	 * The whole argument object when the call carried one and the tool takes no named
	 * argument, as opposed to a stray string that is not an object.
	 * @param arguments the raw tool-call arguments, possibly null
	 * @return the object text, or blank when the call was not an object
	 */
	public static String object(String arguments) {
		String raw = (arguments != null) ? arguments.trim() : "";
		if (!raw.startsWith("{")) {
			return "";
		}
		try {
			JSON.readTree(raw);
			return raw;
		}
		catch (Exception ignored) {
			return "";
		}
	}

}
