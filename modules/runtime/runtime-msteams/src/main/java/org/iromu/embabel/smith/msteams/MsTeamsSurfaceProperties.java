/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

// The surface's own knobs, under embabel-smith.msteams; the engine's knobs — the spec
// source, the trust tier, the trace directory, the skills folder — stay under the shared
// embabel-smith key set the launcher enables beside these. The Bot Framework's own
// constants live in the code that needs them, not here.
@ConfigurationProperties(prefix = "embabel-smith.msteams")
public record MsTeamsSurfaceProperties(String appId, String appSecret, @DefaultValue("false") boolean authEnabled,
		@DefaultValue("https://login.botframework.com/v1/.well-known/openidconfiguration") String openidMetadataUrl,
		@DefaultValue("echo") String delivery, @DefaultValue("true") boolean cardsEnabled,
		@DefaultValue("""
				👋 Hi everyone! I'm **[Bot Name]**, an AI-powered assistant.

				I'm an artificial intelligence system, not a human participant. I can help answer questions, provide information, assist with tasks and participate in conversations when relevant.

				You can interact with me by mentioning **@[Bot Name]**.

				Please be aware that AI-generated responses may contain errors and should be verified when accuracy is important.

				Looking forward to helping!""") String greeting) {

	boolean connectorDelivery() {
		return "connector".equalsIgnoreCase(this.delivery);
	}

}
