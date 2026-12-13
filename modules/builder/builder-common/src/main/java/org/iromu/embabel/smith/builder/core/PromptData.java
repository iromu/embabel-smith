/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

public final class PromptData {

	private PromptData() {
	}

	public static String block(String tag, String content) {
		return '<' + tag + ">\n" + content + "\n</" + tag + '>';
	}

}
