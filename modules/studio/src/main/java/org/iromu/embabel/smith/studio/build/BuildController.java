/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.build;

import java.util.List;

import org.iromu.embabel.smith.builder.BuildObserver;
import org.iromu.embabel.smith.builder.BuildOptions;
import org.iromu.embabel.smith.builder.BuildResult;
import org.iromu.embabel.smith.builder.blueprint.BlueprintLoader;
import org.iromu.embabel.smith.builder.blueprint.ProcessExtractor;
import org.iromu.embabel.smith.builder.core.BuildTarget;
import org.iromu.embabel.smith.builder.core.GenerationTechnique;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.skill.SkillBuildResult;
import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BuildController {

	private final BuildFn builder;

	private final SkillBuildFn skillBuilder;

	private final ModelEndpointConfig endpoint;

	private final BlueprintLoader loader;

	private final ProcessExtractor extractor;

	public BuildController(BuildFn builder, SkillBuildFn skillBuilder, ModelEndpointConfig endpoint,
			BlueprintLoader loader, ProcessExtractor extractor) {
		this.builder = builder;
		this.skillBuilder = skillBuilder;
		this.endpoint = endpoint;
		this.loader = loader;
		this.extractor = extractor;
	}

	@PostMapping("/api/build")
	public BuildResponse build(@RequestBody BuildRequest request) {
		return runBuild(request);
	}

	// The whole build — guards, input resolution, the model-dependent build — as one
	// call, so the plain endpoint and the streaming one answer from one source of truth.
	BuildResponse runBuild(BuildRequest request) {
		return runBuild(request, BuildObserver.NOOP);
	}

	// The same build with the observer the streaming endpoint carries: the stages and the
	// details it hears leave as frames of the stream beside the model's tokens.
	BuildResponse runBuild(BuildRequest request, BuildObserver observer) {
		boolean hasDescription = (request.description() != null) && !request.description().isBlank();
		boolean hasDocs = (request.docsPath() != null) && !request.docsPath().isBlank();
		if (hasDescription && hasDocs) {
			return BuildResponse.blocked("input", null, List.of("Provide a description or a docs path, not both."),
					"Provide a description or a docs path, not both.");
		}
		if (!hasDescription && !hasDocs) {
			return BuildResponse.blocked("input", null,
					List.of("No description provided; describe the spec to build, or point at a directory of "
							+ "business-process docs."),
					"No description provided; describe the spec to build, or point at a directory of "
							+ "business-process docs.");
		}
		String configError = this.endpoint.configError();
		if (configError != null) {
			return BuildResponse.noEndpoint(configError);
		}
		BuildTarget target;
		try {
			target = BuildTarget.parse((request.target() == null || request.target().isBlank())
					? BuildTarget.AGENT_SPEC.id() : request.target());
		}
		catch (IllegalArgumentException ex) {
			return BuildResponse.blocked("input", null, List.of(ex.getMessage()), ex.getMessage());
		}
		try {
			PublishTarget publishTarget = (request.outputSource() == null || request.outputSource().isBlank()) ? null
					: PublishTarget.parse(request.outputSource());
			String description = BuildObserver.observed("prepare", observer,
					() -> resolveDescription(request, observer));
			if (description == null || description.isBlank()) {
				return BuildResponse.blocked("input", null,
						List.of("The input produced no build description"
								+ (hasDocs ? " from the documents at " + request.docsPath() : "") + "."),
						"The input produced no build description.");
			}
			BuildOptions options = new BuildOptions(
					(request.maxRefine() == null) ? BuildOptions.DEFAULT_MAX_REFINE : request.maxRefine(),
					BuildOptions.DEFAULT_SCORE_GATE, request.overwrite() != null && request.overwrite(),
					request.push() != null && request.push(), GenerationTechnique.SINGLE_SHOT, target,
					BuildOptions.DEFAULT_MIN_LIFT, request.model());
			return (target == BuildTarget.SKILL)
					? BuildResponse.of(this.skillBuilder.build(description, publishTarget, options, observer))
					: BuildResponse.of(this.builder.build(description, publishTarget, options, observer));
		}
		catch (Exception ex) {
			String message = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
			return BuildResponse.blocked("build", null, List.of(message), message);
		}
	}

	/**
	 * The build description: the description itself, or the docs corpus, or — when
	 * {@code extract} is asked for — the process the discovery prompt reconstructs from
	 * the corpus, as the CLI's {@code --extract} does.
	 */
	private String resolveDescription(BuildRequest request, BuildObserver observer) {
		if (!hasText(request.docsPath())) {
			return request.description();
		}
		String corpus = this.loader.resolve(null, request.docsPath());
		if (!Boolean.TRUE.equals(request.extract())) {
			return corpus;
		}
		observer.event("prepare", "extracting the process description from the documents");
		return this.extractor.extract(corpus, request.model());
	}

	private static boolean hasText(String value) {
		return (value != null) && !value.isBlank();
	}

	/**
	 * The model-dependent build: description + output source + options + observer to a
	 * build result. The observer carries the build's progress; a caller that wants none
	 * passes {@link BuildObserver#NOOP}.
	 */
	@FunctionalInterface
	public interface BuildFn {

		BuildResult build(String description, PublishTarget target, BuildOptions options, BuildObserver observer);

		default BuildResult build(String description, PublishTarget target, BuildOptions options) {
			return build(description, target, options, BuildObserver.NOOP);
		}

	}

	/**
	 * The model-dependent skill build: the same seam the agent-spec build offers, for the
	 * skill target's own gates.
	 */
	@FunctionalInterface
	public interface SkillBuildFn {

		SkillBuildResult build(String description, PublishTarget target, BuildOptions options, BuildObserver observer);

		default SkillBuildResult build(String description, PublishTarget target, BuildOptions options) {
			return build(description, target, options, BuildObserver.NOOP);
		}

	}

}
