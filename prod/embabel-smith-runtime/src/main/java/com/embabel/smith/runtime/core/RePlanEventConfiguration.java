/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Declares the {@link RePlanEvents} listener so the booted platform fans process events
 * to it.
 *
 * <p>
 * The platform composes every {@code AgenticEventListener} bean it is handed, so the only
 * thing a host has to do to have a run's re-plan requests and platform retries appear is
 * to have the bean. Declaring it here rather than annotating the class means a host that
 * wants a different recorder — or none — still gets the last word, which is why the bean
 * is {@code @ConditionalOnMissingBean}.
 *
 * @author Ivan Rodriguez
 */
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
