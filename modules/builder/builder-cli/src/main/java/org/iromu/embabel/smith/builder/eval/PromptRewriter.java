/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

@FunctionalInterface
public interface PromptRewriter {

	String rewrite(String currentPrompt, String failureFeedback);

	// The default ignores the model, so a fake that only answers for the configured model
	// keeps working.
	default String rewrite(String currentPrompt, String failureFeedback, String model) {
		return rewrite(currentPrompt, failureFeedback);
	}

}
