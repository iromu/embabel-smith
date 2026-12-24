/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Offers the form awaitable's serializer to any boot that turns process persistence on.
 * The platform's process repository collects every
 * {@link com.embabel.agent.core.persistence.BlackboardEntrySerializer} bean it finds;
 * without this one the Jackson fallback cannot reconstruct a parked form awaitable, so a
 * parked run would not survive a restart. The bean is harmless where persistence is off —
 * the repository never asks for it.
 *
 * @author Ivan Rodriguez
 */
@AutoConfiguration
public class FormStepAutoConfiguration {

	@Bean
	@ConditionalOnMissingBean
	public FormAwaitableSerializer formAwaitableSerializer() {
		return new FormAwaitableSerializer();
	}

}
