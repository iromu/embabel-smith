/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import org.iromu.embabel.smith.builder.core.SpecPromptCaller;

public final class LlmJson {

	private LlmJson() {
	}

	public static <T> T callAndParse(SpecPromptCaller caller, String system, String user, int attempts, String label,
			ThrowingJsonParser<T> parser) {
		Exception last = null;
		for (int attempt = 0; attempt < attempts; attempt++) {
			try {
				String json = extractJson(caller.call(system, user));
				try {
					return parser.parse(json);
				}
				catch (Exception malformed) {
					// A code-carrying answer malforms the same way on every replay —
					// the failure is in the escaping, not a transient blip — so repair
					// offline first and spend a model call only when that is not enough.
					return parser.parse(repair(json));
				}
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
	 * a whole build.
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
		int start = s.indexOf('{');
		// A fence only wraps the document when it precedes the document's own brace; a
		// fence inside a string value — the fenced examples a skill body carries — is
		// content, and stripping at it cuts the document apart.
		if (fence >= 0 && (start < 0 || fence < start)) {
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
		start = s.indexOf('{');
		int end = s.lastIndexOf('}');
		if (start < 0 || end < 0 || end < start) {
			throw new IllegalStateException("No JSON object found in the model answer");
		}
		return s.substring(start, end + 1);
	}

	/**
	 * Repairs the escaping malformations a model produces when the JSON carries code: a
	 * document escaped as though it sat inside another JSON string, escape sequences JSON
	 * does not define, and raw control characters inside strings. Offline and
	 * deterministic, applied only to an answer that failed to parse — a valid document
	 * never reaches it, and one it repairs parses to the text the model meant.
	 * @param json the extracted but unparseable answer.
	 * @return the repaired text, for the caller to parse again.
	 */
	static String repair(String json) {
		return escapeStringContents(decodeOuterEscaping(json));
	}

	// The whole document escaped as one JSON string — {\"a\": 1} — parses nowhere; the
	// tell is a brace followed by a backslash, which no valid document begins with.
	private static String decodeOuterEscaping(String s) {
		if (s.length() < 2 || (s.charAt(0) != '{' && s.charAt(0) != '[') || s.charAt(1) != '\\') {
			return s;
		}
		StringBuilder out = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c != '\\' || i + 1 == s.length()) {
				out.append(c);
				continue;
			}
			char n = s.charAt(++i);
			switch (n) {
				case '"' -> out.append('"');
				case '\\' -> out.append('\\');
				case '/' -> out.append('/');
				case 'b' -> out.append('\b');
				case 'f' -> out.append('\f');
				case 'n' -> out.append('\n');
				case 'r' -> out.append('\r');
				case 't' -> out.append('\t');
				case 'u' -> {
					String hex = hexQuartet(s, i + 1);
					if (hex != null) {
						out.append((char) Integer.parseInt(hex, 16));
						i += 4;
					}
					else {
						out.append('\\').append(n);
					}
				}
				default -> out.append('\\').append(n);
			}
		}
		return out.toString();
	}

	private static String escapeStringContents(String s) {
		StringBuilder out = new StringBuilder(s.length() + 16);
		boolean inString = false;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (!inString) {
				inString = (c == '"');
				out.append(c);
				continue;
			}
			switch (c) {
				case '"' -> {
					inString = false;
					out.append(c);
				}
				case '\\' -> {
					if (i + 1 == s.length()) {
						out.append("\\\\");
					}
					else {
						char n = s.charAt(++i);
						if (n == 'u' && hexQuartet(s, i + 1) != null) {
							out.append("\\u").append(hexQuartet(s, i + 1));
							i += 4;
						}
						else if (isJsonEscape(n)) {
							out.append('\\').append(n);
						}
						else {
							// Keep the source character behind an escaped backslash: the
							// model wrote it as code — a regex class, a quote escaped
							// inside a string literal — and dropping it rewrites the
							// code.
							out.append("\\\\").append(n);
						}
					}
				}
				default -> {
					if (c < 0x20) {
						out.append(escapeControl(c));
					}
					else {
						out.append(c);
					}
				}
			}
		}
		return out.toString();
	}

	private static boolean isJsonEscape(char c) {
		return c == '"' || c == '\\' || c == '/' || c == 'b' || c == 'f' || c == 'n' || c == 'r' || c == 't';
	}

	private static String hexQuartet(String s, int from) {
		if (from + 4 > s.length()) {
			return null;
		}
		String hex = s.substring(from, from + 4);
		for (char c : hex.toCharArray()) {
			if (Character.digit(c, 16) < 0) {
				return null;
			}
		}
		return hex;
	}

	private static String escapeControl(char c) {
		return switch (c) {
			case '\n' -> "\\n";
			case '\r' -> "\\r";
			case '\t' -> "\\t";
			default -> String.format("\\u%04x", (int) c);
		};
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
