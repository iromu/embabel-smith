/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

@FunctionalInterface
public interface SpecPromptCaller {

	String call(String system, String user);

	// The default ignores the model, so a canned offline fake that answers for the
	// configured model keeps working.
	default String call(String system, String user, String model) {
		return call(system, user);
	}

}
