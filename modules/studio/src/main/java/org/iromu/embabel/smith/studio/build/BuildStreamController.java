/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.build;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.iromu.embabel.smith.builder.BuildObserver;
import org.iromu.embabel.smith.runtime.streaming.TokenDeltaRegistry;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// The build as the Author pane watches it happen: the same build the plain endpoint runs, on
// a thread of its own, with the model's tokens streaming to the caller as they are produced,
// the build's progress riding beside them — a frame per stage motion and per observable
// detail — and the build's answer arriving as the stream's last event. The deltas ride the
// boot's reply-streaming switch — with it off the registry is absent, the stream carries only
// the answer, and the build is unchanged.
@RestController
public class BuildStreamController {

	// A build on a slow endpoint runs for minutes; the stream outlives them all.
	private static final long STREAM_TIMEOUT_MILLIS = 30 * 60 * 1000L;

	private static final AutoCloseable NO_SCOPE = () -> {
	};

	private final BuildController builds;

	private final ObjectProvider<TokenDeltaRegistry> tokenDeltas;

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	public BuildStreamController(BuildController builds, ObjectProvider<TokenDeltaRegistry> tokenDeltas) {
		this.builds = builds;
		this.tokenDeltas = tokenDeltas;
	}

	@PostMapping(value = "/api/build/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter stream(@RequestBody BuildRequest request) {
		SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MILLIS);
		this.executor.execute(() -> run(emitter, request));
		return emitter;
	}

	void run(SseEmitter emitter, BuildRequest request) {
		TokenDeltaRegistry registry = this.tokenDeltas.getIfAvailable();
		AutoCloseable scope = (registry != null) ? registry.openThreadScope((delta) -> sendDelta(emitter, delta))
				: NO_SCOPE;
		try {
			emitter
				.send(Map.of("type", "done", "response", this.builds.runBuild(request, new StreamObserver(emitter))));
			emitter.complete();
		}
		catch (Exception ex) {
			sendError(emitter, ex);
		}
		finally {
			try {
				scope.close();
			}
			catch (Exception ignored) {
				// The thread is done with the scope; nothing is left to close.
			}
		}
	}

	// A sink that failed — the client abandoned the stream — must not kill the build over
	// it; the publish path swallows the failure and the build answers.
	private void sendDelta(SseEmitter emitter, String delta) {
		try {
			emitter.send(Map.of("type", "delta", "text", delta));
		}
		catch (Exception ex) {
			throw new IllegalStateException("the build stream is gone", ex);
		}
	}

	private void sendError(SseEmitter emitter, Exception ex) {
		String message = (ex.getMessage() != null) ? ex.getMessage() : ex.toString();
		try {
			emitter.send(Map.of("type", "error", "message", message));
			emitter.complete();
		}
		catch (Exception sendFailure) {
			emitter.completeWithError(sendFailure);
		}
	}

	// The build's progress as frames of this stream: a stage's motion with its runtime,
	// and
	// the observable detail of what the stage is doing — the draft's shape, an eval
	// round, a
	// run's step or tool. One observer per stream: the emitter belongs to one build.
	private static final class StreamObserver implements BuildObserver {

		private final SseEmitter emitter;

		StreamObserver(SseEmitter emitter) {
			this.emitter = emitter;
		}

		@Override
		public void stage(String stage, StageState state, long elapsedMillis) {
			send(Map.<String, Object>of("type", "stage", "stage", stage, "state", state.name().toLowerCase(Locale.ROOT),
					"elapsedMillis", elapsedMillis));
		}

		@Override
		public void event(String kind, String message) {
			send(Map.<String, Object>of("type", "event", "kind", kind, "message", message));
		}

		private void send(Map<String, Object> frame) {
			try {
				this.emitter.send(frame);
			}
			catch (Exception ex) {
				throw new IllegalStateException("the build stream is gone", ex);
			}
		}

	}

}
