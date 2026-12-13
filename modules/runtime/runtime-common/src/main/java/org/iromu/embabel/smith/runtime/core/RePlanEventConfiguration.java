/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// @ConditionalOnMissingBean so a host that wants a different recorder — or none — keeps the last word.
@Configuration(proxyBeanMethods = false)
public class RePlanEventConfiguration {

	/**
	 * The listener that turns a re-plan request and a platform retry into run lines.
	 * @return the recorder the platform will fan process events to
	 */
	@Bean
	@ConditionalOnMissingBean
	public RePlanEvents rePlanEvents() {
		return new RePlanEvents();
	}

}
