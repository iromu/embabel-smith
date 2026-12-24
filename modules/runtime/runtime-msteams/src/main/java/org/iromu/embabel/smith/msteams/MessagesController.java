/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.node.ObjectNode;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

// The Bot Framework messaging endpoint: the channel POSTs one activity here, and this
// answers with the activities the surface sends back under "activities" — the shape the
// Agents Playground reads off an expectReplies response; connector mode answers with an
// empty list, where the reply travels through the connector instead.
//
// The token check stands here rather than in a filter because the contract's last check
// — the token's serviceUrl claim against the activity's own serviceUrl — needs the
// parsed activity, and a filter would have to read the body a second time to get it.
// With the auth switch off the validator bean is absent and the check is skipped whole:
// that is the Agents Playground's local loop, where activities carry no token.
@RestController
public class MessagesController {

	private static final Logger log = LoggerFactory.getLogger(MessagesController.class);

	private final ActivityRouter router;

	private final ObjectProvider<ActivityJwtValidator> validators;

	public MessagesController(ActivityRouter router, ObjectProvider<ActivityJwtValidator> validators) {
		this.router = router;
		this.validators = validators;
	}

	@PostMapping(value = "/api/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Map<String, List<ObjectNode>>> messages(
			@RequestHeader(name = "Authorization", required = false) String authorization,
			@RequestBody TeamsActivity activity) {
		var validator = this.validators.getIfAvailable();
		if (validator != null) {
			var rejection = validator.rejection(authorization, activity);
			if (rejection.isPresent()) {
				log.warn("refused an activity: {}", rejection.get());
				return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
			}
		}
		return ResponseEntity.ok(Map.of("activities", this.router.handle(activity)));
	}

}
