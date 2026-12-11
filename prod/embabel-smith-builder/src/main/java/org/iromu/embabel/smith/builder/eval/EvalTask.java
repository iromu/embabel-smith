/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.util.List;

public record EvalTask(String name, String input, String expected) {

	public static List<EvalTask> smokeDefault() {
		return List.of(new EvalTask("runs-and-produces-output", "Describe your use case.", ""));
	}
}
