/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.compose;

import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleStamper;
import org.iromu.embabel.smith.builder.publish.CollisionException;
import org.iromu.embabel.smith.builder.publish.FolderPublisher;
import org.iromu.embabel.smith.builder.publish.GitPublisher;
import org.iromu.embabel.smith.builder.publish.PublishResult;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.publish.Publisher;
import org.iromu.embabel.smith.specformat.model.AgentSpec;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ComposeController {

	private final LifecycleStamper stamper = new LifecycleStamper();

	@PostMapping("/api/compose")
	public ComposeResponse compose(@RequestBody ComposeRequest request) {
		String validationError = validate(request);
		if (validationError != null) {
			return ComposeResponse.failed(validationError);
		}
		AgentSpec spec = request.spec();
		try {
			PublishTarget target = PublishTarget.parse(request.source());
			LifecycleMetadata lifecycle = this.stamper.stamp(spec, 0.0);
			try (Publisher publisher = publisherFor(target)) {
				PublishResult published = publisher.publish(spec, lifecycle,
						request.overwrite() != null && request.overwrite(), request.push() != null && request.push());
				return ComposeResponse.published(spec.name(), spec.goal().name(), PublishInfo.of(published),
						LifecycleInfo.of(lifecycle));
			}
		}
		catch (CollisionException ex) {
			return ComposeResponse.failed(ex.getMessage());
		}
		catch (Exception ex) {
			String message = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
			return ComposeResponse.failed(message);
		}
	}

	private static String validate(ComposeRequest request) {
		if (request.source() == null || request.source().isBlank()) {
			return "No source provided; pick where to publish the spec.";
		}
		AgentSpec spec = request.spec();
		if (spec == null) {
			return "No spec provided; author a goal and at least one step.";
		}
		if (spec.goal() == null || !spec.goal().isExported()) {
			return "The flow needs an exported goal (the type the run returns).";
		}
		if (spec.steps().isEmpty()) {
			return "The flow needs at least one action step.";
		}
		String goalOutput = spec.goal().outputTypeName();
		boolean goalProduced = spec.steps()
			.stream()
			.anyMatch((s) -> goalOutput != null && goalOutput.equals(s.outputTypeName()));
		if (!goalProduced) {
			return "No step produces the goal's output type '" + goalOutput + "'; the goal is unreachable.";
		}
		return null;
	}

	private static Publisher publisherFor(PublishTarget target) {
		return switch (target.type()) {
			case FOLDER -> new FolderPublisher(target);
			case GIT -> new GitPublisher(target);
		};
	}

}
