/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.remote;

import java.util.List;

public record AdvertisedAction(String name, String description, List<String> inputTypeNames) {

	/** The one input type this product's single text box can supply. */
	public static final String USER_INPUT = "com.embabel.agent.domain.io.UserInput";

	public boolean singleUserInput() {
		return this.inputTypeNames.size() == 1 && USER_INPUT.equals(this.inputTypeNames.get(0));
	}

}
