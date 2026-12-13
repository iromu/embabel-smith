/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.validator;

import java.util.Set;
import java.util.regex.Pattern;

final class SchemaAuthor {

	/** Upper bound for a {@code metadata.author} value; longer values are malformed. */
	static final int AUTHOR_MAX_LENGTH = 256;

	// \w@\w excludes social handles like "Jane Doe (@jdoe)"; UNICODE_CHARACTER_CLASS
	// keeps \w Unicode-aware.
	private static final Pattern BARE_EMAIL_PATTERN = Pattern.compile("[^\\s<>@]*\\w@\\w[^\\s<>@]*",
			Pattern.UNICODE_CHARACTER_CLASS);

	// ZWNJ/ZWJ stay allowed: Persian, Arabic and Devanagari names need them to render
	// correctly.
	private static final Set<Integer> UNSAFE_AUTHOR_FORMAT_CHARS = Set.of((int) '\u061C', // ARABIC
																							// LETTER
																							// MARK
			(int) '\u200E', // LEFT-TO-RIGHT MARK
			(int) '\u200F', // RIGHT-TO-LEFT MARK
			(int) '\u202A', // LEFT-TO-RIGHT EMBEDDING
			(int) '\u202B', // RIGHT-TO-LEFT EMBEDDING
			(int) '\u202C', // POP DIRECTIONAL FORMATTING
			(int) '\u202D', // LEFT-TO-RIGHT OVERRIDE
			(int) '\u202E', // RIGHT-TO-LEFT OVERRIDE
			(int) '\u2066', // LEFT-TO-RIGHT ISOLATE
			(int) '\u2067', // RIGHT-TO-LEFT ISOLATE
			(int) '\u2068', // FIRST STRONG ISOLATE
			(int) '\u2069', // POP DIRECTIONAL ISOLATE
			(int) '\uFEFF' // ZERO WIDTH NO-BREAK SPACE (byte-order mark)
	);

	private SchemaAuthor() {
	}

	// Plain attribution carrying angle brackets or an @ is a broken "Name <email>"
	// attempt, not a name.
	static String authorValueProblem(String author) {
		int length = author.codePointCount(0, author.length());
		if (length > AUTHOR_MAX_LENGTH) {
			return "is longer than " + AUTHOR_MAX_LENGTH + " characters";
		}
		for (int i = 0; i < author.length();) {
			int cp = author.codePointAt(i);
			i += Character.charCount(cp);
			if (UNSAFE_AUTHOR_FORMAT_CHARS.contains(cp) || isUnsafeCategory(cp)) {
				return "contains control, private-use, or bidirectional formatting characters";
			}
		}
		if (SchemaPolicy.AUTHOR_SHAPE_PATTERN.matcher(author).matches()) {
			return null;
		}
		if (author.indexOf('<') >= 0 || author.indexOf('>') >= 0) {
			return "uses angle brackets but is not of the form 'Name <email@host>'";
		}
		if (BARE_EMAIL_PATTERN.matcher(author).find()) {
			return "contains an email address that is not in the form 'Name <email@host>'";
		}
		if (!hasLetterOrDigit(author)) {
			return "has no letters or digits";
		}
		return null;
	}

	private static boolean isUnsafeCategory(int codePoint) {
		int type = Character.getType(codePoint);
		return type == Character.CONTROL || type == Character.SURROGATE || type == Character.PRIVATE_USE;
	}

	private static boolean hasLetterOrDigit(String value) {
		for (int i = 0; i < value.length();) {
			int cp = value.codePointAt(i);
			i += Character.charCount(cp);
			int type = Character.getType(cp);
			if (Character.isLetter(cp) || Character.isDigit(cp) || type == Character.LETTER_NUMBER
					|| type == Character.OTHER_NUMBER) {
				return true;
			}
		}
		return false;
	}

	static String truncate(String value, int maxCodePoints) {
		if (value == null) {
			return null;
		}
		int length = value.codePointCount(0, value.length());
		if (length <= maxCodePoints) {
			return value;
		}
		return value.substring(0, value.offsetByCodePoints(0, maxCodePoints));
	}

}
