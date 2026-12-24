/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.build;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.builder.BuildObserver;
import org.iromu.embabel.smith.builder.BuildResult;
import org.iromu.embabel.smith.builder.blueprint.BlueprintLoader;
import org.iromu.embabel.smith.builder.blueprint.ProcessExtractor;
import org.iromu.embabel.smith.builder.core.SpecPromptCaller;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleState;
import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;
import org.iromu.embabel.smith.runtime.streaming.TokenDeltaRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the build stream: the model's tokens ride the registry's thread scope
 * as deltas, the build's answer closes the stream as its last event, an input refusal
 * arrives the same way, and a boot without the reply-streaming switch still answers.
 */
class BuildStreamControllerTest {

	@Test
	void theModelsTokensStreamAsDeltasAndTheAnswerClosesTheStream() {
		var registry = new TokenDeltaRegistry();
		var controller = controller(configured(), provider(registry), (desc, target, options, observer) -> {
			var scope = registry.threadScope();
			if (scope != null) {
				scope.accept("Hello");
				scope.accept(" world");
			}
			return BuildResult.built("summarizer", 1.0, null,
					new LifecycleMetadata("hash", 1.0, LifecycleState.ACTIVE, "now"), null);
		});
		var emitter = new CapturingEmitter();

		controller.run(emitter, new BuildRequest("a summarizer", "", null, null, null, null, null, null, null));

		// The prepare stage's two frames lead; the deltas and the answer follow.
		assertThat(emitter.events).hasSize(5);
		assertThat(emitter.events.get(2)).isEqualTo(Map.of("type", "delta", "text", "Hello"));
		assertThat(emitter.events.get(3)).isEqualTo(Map.of("type", "delta", "text", " world"));
		var done = (Map<?, ?>) emitter.events.get(4);
		assertThat(done.get("type")).isEqualTo("done");
		var response = (BuildResponse) done.get("response");
		assertThat(response.status()).isEqualTo("BUILT");
		assertThat(response.packName()).isEqualTo("summarizer");
	}

	@Test
	void theBuildsProgressRidesTheStreamBesideTheTokens() {
		var controller = controller(configured(), provider(null), (desc, target, options, observer) -> {
			observer.stage("compile", BuildObserver.StageState.STARTED, 0L);
			observer.event("draft", "draft 'summarizer': goal 'explain' → String");
			observer.stage("compile", BuildObserver.StageState.DONE, 42L);
			return BuildResult.built("summarizer", 1.0, null,
					new LifecycleMetadata("hash", 1.0, LifecycleState.ACTIVE, "now"), null);
		});
		var emitter = new CapturingEmitter();

		controller.run(emitter, new BuildRequest("a summarizer", "", null, null, null, null, null, null, null));

		// The prepare stage's two frames lead; the build's own frames follow.
		assertThat(emitter.events).hasSize(6);
		assertThat(emitter.events).containsSubsequence(
				Map.of("type", "stage", "stage", "compile", "state", "started", "elapsedMillis", 0L),
				Map.of("type", "event", "kind", "draft", "message", "draft 'summarizer': goal 'explain' → String"),
				Map.of("type", "stage", "stage", "compile", "state", "done", "elapsedMillis", 42L));
		var done = (Map<?, ?>) emitter.events.get(5);
		assertThat(done.get("type")).isEqualTo("done");
	}

	@Test
	void anInputRefusalArrivesAsTheStreamsAnswer() {
		var controller = controller(configured(), provider(null), neverBuilds());
		var emitter = new CapturingEmitter();

		controller.run(emitter,
				new BuildRequest("a summarizer", "folder:/tmp/out", null, null, null, null, "/docs", null, null));

		assertThat(emitter.events).hasSize(1);
		var done = (Map<?, ?>) emitter.events.get(0);
		assertThat(done.get("type")).isEqualTo("done");
		assertThat(((BuildResponse) done.get("response")).error()).contains("not both");
	}

	@Test
	void aBootWithoutTheStreamingSwitchStillAnswers() {
		var controller = controller(configured(), provider(null), (desc, target, options, observer) -> BuildResult
			.built("summarizer", 1.0, null, new LifecycleMetadata("hash", 1.0, LifecycleState.ACTIVE, "now"), null));
		var emitter = new CapturingEmitter();

		controller.run(emitter, new BuildRequest("a summarizer", "", null, null, null, null, null, null, null));

		assertThat(emitter.events).hasSize(3);
		assertThat(((Map<?, ?>) emitter.events.get(2)).get("type")).isEqualTo("done");
	}

	private static BuildStreamController controller(ModelEndpointConfig endpoint,
			ObjectProvider<TokenDeltaRegistry> tokenDeltas, BuildController.BuildFn builder) {
		return new BuildStreamController(
				new BuildController(builder, neverBuildsSkill(), endpoint, new BlueprintLoader(), extractor("unused")),
				tokenDeltas);
	}

	private static BuildController.BuildFn neverBuilds() {
		return (desc, target, options, observer) -> {
			throw new AssertionError("must not build");
		};
	}

	private static BuildController.SkillBuildFn neverBuildsSkill() {
		return (desc, target, options, observer) -> {
			throw new AssertionError("must not build a skill");
		};
	}

	private static ObjectProvider<TokenDeltaRegistry> provider(TokenDeltaRegistry registry) {
		return new ObjectProvider<>() {
			@Override
			public TokenDeltaRegistry getIfAvailable() {
				return registry;
			}
		};
	}

	private static ProcessExtractor extractor(String unused) {
		SpecPromptCaller caller = (system, user) -> unused;
		return new ProcessExtractor(caller, "template");
	}

	private static ModelEndpointConfig configured() {
		return new ModelEndpointConfig("http://localhost:4000", "key", "gpt", "gpt");
	}

	/**
	 * A plain SseEmitter that records every send, standing in for the HTTP connection.
	 */
	private static final class CapturingEmitter extends SseEmitter {

		private final List<Object> events = new ArrayList<>();

		@Override
		public void send(Object object) {
			this.events.add(object);
		}

	}

}
