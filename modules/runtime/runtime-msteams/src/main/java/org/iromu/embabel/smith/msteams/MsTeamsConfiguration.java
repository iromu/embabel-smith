/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// The two protocol clients, each behind the switch that needs it: the token validator
// only when inbound auth is on, the connector client only when delivery runs through
// the connector. Both refuse a boot their switch cannot serve — auth without the App ID
// has no audience to verify against, connector delivery without the bot's credentials
// can never send, and connector delivery without inbound auth would run on whichever
// activity arrives first and send the bot's tenant token to the serviceUrl it names.
@Configuration(proxyBeanMethods = false)
public class MsTeamsConfiguration {

	@Bean
	@ConditionalOnProperty(prefix = "embabel-smith.msteams", name = "auth-enabled", havingValue = "true")
	public ActivityJwtValidator activityJwtValidator(MsTeamsSurfaceProperties settings) {
		if (isBlank(settings.appId())) {
			throw new IllegalStateException("embabel-smith.msteams.auth-enabled needs embabel-smith.msteams.app-id: "
					+ "the activity token's audience is the bot's Microsoft App ID");
		}
		return new ActivityJwtValidator(settings.appId(), settings.openidMetadataUrl());
	}

	@Bean
	@ConditionalOnProperty(prefix = "embabel-smith.msteams", name = "delivery", havingValue = "connector")
	public BotConnectorClient botConnectorClient(MsTeamsSurfaceProperties settings) {
		if (isBlank(settings.appId()) || isBlank(settings.appSecret())) {
			throw new IllegalStateException("embabel-smith.msteams.delivery=connector needs the bot's app-id and "
					+ "app-secret: the connector sends with a service token from the botframework.com tenant");
		}
		if (!settings.authEnabled()) {
			throw new IllegalStateException("embabel-smith.msteams.delivery=connector needs auth-enabled=true: "
					+ "without inbound auth the bot runs on any posted activity and sends its tenant token to "
					+ "the serviceUrl that activity names");
		}
		return new BotConnectorClient(settings.appId(), settings.appSecret(), BotConnectorClient.TOKEN_URL);
	}

	private static boolean isBlank(String value) {
		return (value == null) || value.isBlank();
	}

}
