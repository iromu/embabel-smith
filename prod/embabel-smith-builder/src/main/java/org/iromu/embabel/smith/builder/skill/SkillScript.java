/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import java.util.regex.Pattern;

public record SkillScript(String path, String content) {

	/** The folder a skill's scripts live in, per the Agent Skills format. */
	public static final String FOLDER = "scripts";

	/**
	 * A script file name: a bare name, no directory, no {@code ..}, ending in
	 * {@code .js}. The leading character is restricted so a name cannot be a hidden file
	 * or an operator-looking string; the rest allows the hyphen and underscore a real
	 * script name uses.
	 */
	private static final Pattern FILE_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*\\.js");

	public SkillScript {
		if (!isInScriptFolder(path)) {
			throw new IllegalArgumentException("A skill script must live at scripts/<name>.js, not '" + path + "'");
		}
		content = (content != null) ? content : "";
	}

	public static SkillScript of(String declaredPath, String content) {
		return new SkillScript(FOLDER + "/" + fileName(declaredPath), content);
	}

	/**
	 * The file name of a script path — the part after the last separator, which is what
	 * {@link #of} re-addresses under {@code scripts/}.
	 * @param declaredPath the path as declared.
	 * @return the bare file name.
	 */
	private static String fileName(String declaredPath) {
		if (declaredPath == null) {
			throw new IllegalArgumentException("A skill script must name a .js file");
		}
		String normalized = declaredPath.trim().replace('\\', '/');
		int lastSeparator = normalized.lastIndexOf('/');
		String name = (lastSeparator < 0) ? normalized : normalized.substring(lastSeparator + 1);
		if (!FILE_NAME.matcher(name).matches()) {
			throw new IllegalArgumentException("A skill script must be a .js file name, not '" + declaredPath + "'");
		}
		return name;
	}

	private static boolean isInScriptFolder(String path) {
		return path != null
				&& (path.startsWith(FOLDER + "/") && FILE_NAME.matcher(path.substring(FOLDER.length() + 1)).matches());
	}

}
