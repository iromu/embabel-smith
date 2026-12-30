/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;

import com.embabel.agent.api.validation.guardrails.AssistantMessageGuardRail;
import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.thinking.ThinkingResponse;
import com.embabel.common.core.validation.ValidationResult;

/**
 * Base for reply-target output guardrails: checks the delivered assistant text.
 *
 * <p>
 * Implements the {@link ThinkingResponse} overload by extracting the converted result and
 * delegating to {@link #validate(String, Blackboard)}, so subclasses check a single
 * string regardless of whether the platform hands them a raw string or a thinking
 * response.
 */
public abstract class AbstractReplyGuardRail implements AssistantMessageGuardRail {

	@Override
	public ValidationResult validate(ThinkingResponse<?> response, Blackboard blackboard) {
		if (response == null || !response.hasResult()) {
			return new ValidationResult(true, List.of());
		}
		Object result = response.getResult();
		if (result instanceof String text) {
			return validate(text, blackboard);
		}
		return validate(String.valueOf(result), blackboard);
	}

}
