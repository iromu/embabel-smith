/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skillgen;

/**
 * The JSON seam for the LLM steps: retries a flaky or malformed model response before
 * giving up.
 *
 * @author Ivan Rodriguez
 */
public final class LlmJson {

	private LlmJson() {
	}

	public static <T> T callAndParse(ChatCaller caller, String system, String user, int attempts, String label,
			ThrowingJsonParser<T> parser) {
		Exception last = null;
		for (int attempt = 0; attempt < attempts; attempt++) {
			try {
				String raw = caller.callJson(system, user);
				return parser.parse(extractJson(raw));
			}
			catch (Exception ex) {
				last = ex;
				if (attempt < attempts - 1) {
					backoff(attempt);
				}
			}
		}
		throw new IllegalStateException("Failed to obtain " + label + " after " + attempts + " attempts: "
				+ ((last != null) ? last.getMessage() : "unknown"), last);
	}

	/**
	 * Rides out transient endpoint blips — a 500 from the upstream, a dropped connection
	 * — with a short linear backoff between attempts, so one brief hiccup does not abort
	 * a whole run.
	 * @param attempt the zero-based attempt that just failed.
	 */
	private static void backoff(int attempt) {
		try {
			Thread.sleep(2000L * (attempt + 1));
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * Strips markdown fences and any surrounding prose, returning the outermost JSON
	 * object. The prompt asks for JSON only, but models occasionally wrap it.
	 * @param raw the raw model answer.
	 * @return the outermost JSON object found in the answer.
	 */
	public static String extractJson(String raw) {
		String s = (raw != null) ? raw.trim() : "";
		int fence = s.indexOf("```");
		if (fence >= 0) {
			String after = s.substring(fence + 3);
			int nl = after.indexOf('\n');
			if (nl >= 0) {
				after = after.substring(nl + 1);
			}
			int close = after.lastIndexOf("```");
			if (close >= 0) {
				after = after.substring(0, close);
			}
			s = after.trim();
		}
		int start = s.indexOf('{');
		int end = s.lastIndexOf('}');
		if (start < 0 || end < 0 || end < start) {
			throw new IllegalStateException("No JSON object found in the model answer");
		}
		return s.substring(start, end + 1);
	}

	/**
	 * A JSON parser that may throw (e.g. Jackson's checked exceptions).
	 *
	 * @param <T> the parsed type.
	 */
	@FunctionalInterface
	public interface ThrowingJsonParser<T> {

		T parse(String json) throws Exception;

	}

}
