/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import com.embabel.agent.api.reference.LlmReference;

// Its own type, not a SpecPromptCaller overload: a default method would compile everywhere yet be silently ignored by every lambda fake.
@FunctionalInterface
public interface ReferenceAwarePromptCaller {

	String call(String system, String user, LlmReference reference);

}
