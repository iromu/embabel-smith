/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.streaming;

import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.spi.loop.LlmMessageRequest;
import com.embabel.agent.spi.loop.LlmMessageResponse;
import com.embabel.agent.spi.loop.RequestAwareLlmMessageSender;
import com.embabel.agent.spi.loop.streaming.LlmInferenceStreamEvent;
import com.embabel.agent.spi.loop.streaming.LlmMessageStreamer;
import com.embabel.agent.spi.support.nativeoutput.NativeStructuredOutputSupportKt;
import com.embabel.chat.Message;
import com.embabel.common.ai.autoconfig.NativeSupport;

// The sender a process with a registered reply sink — or a calling thread with an open
// scope — gets: the model's tokens reach the sink as the stream produces them, and the run
// itself still waits for one complete reply — the stream is aggregated back into the
// response the blocking call would have returned, so nothing above this sender can tell the
// two paths apart.
final class StreamingPublishingMessageSender implements RequestAwareLlmMessageSender {

	// A stream that never completes would hang the run; the blocking call behind the
	// fallback carries its own HTTP timeouts, so this is the streaming path's only guard.
	private static final Duration STREAM_TIMEOUT = Duration.ofMinutes(10);

	private final RequestAwareLlmMessageSender delegate;

	private final LlmMessageStreamer streamer;

	private final String processId;

	private final TokenDeltaRegistry registry;

	// The calling thread's scope sink, captured where the sender was set up: the process
	// had no sink of its own, so the caller hears the call through its thread's scope.
	// Null when the process's own sink is the one publishing.
	private final Consumer<String> scopeSink;

	// The model's native structured-output capability as the service reports it — null
	// when the service names none, which the platform's own decision reads as "no
	// native output", exactly as the delegate sender reads it.
	private final NativeSupport nativeSupport;

	StreamingPublishingMessageSender(RequestAwareLlmMessageSender delegate, LlmMessageStreamer streamer,
			String processId, TokenDeltaRegistry registry, NativeSupport nativeSupport, Consumer<String> scopeSink) {
		this.delegate = delegate;
		this.streamer = streamer;
		this.processId = processId;
		this.registry = registry;
		this.scopeSink = scopeSink;
		this.nativeSupport = nativeSupport;
	}

	@Override
	public LlmMessageResponse call(LlmMessageRequest request) {
		// A structured request the delegate will answer natively — a schema the model
		// binds with its own output mechanism — has no streaming equivalent and keeps
		// the blocking call. A structured request the delegate answers through the
		// schema already in the prompt is an ordinary messages-and-tools call, and the
		// stream carries it too: the platform's own decision, so the two paths never
		// disagree about which call is which.
		if (request.getNativeStructuredOutputRequest() != null && usesNativeStructuredOutput(request)) {
			return this.delegate.call(request);
		}
		try {
			return streamAndPublish(request);
		}
		catch (RuntimeException ex) {
			// A stream that errors, times out, or ends without a final message falls back
			// to the blocking call: the run answers, the surface simply stops typing.
			return this.delegate.call(request);
		}
	}

	@Override
	public LlmMessageResponse call(List<? extends Message> messages, List<? extends Tool> tools) {
		return call(new LlmMessageRequest(messages, tools));
	}

	private LlmMessageResponse streamAndPublish(LlmMessageRequest request) {
		var complete = this.streamer.streamInference(request.getMessages(), request.getTools()).doOnNext((event) -> {
			if (event instanceof LlmInferenceStreamEvent.Content content) {
				publishQuietly(content.getText());
			}
		})
			.filter(LlmInferenceStreamEvent.Complete.class::isInstance)
			.cast(LlmInferenceStreamEvent.Complete.class)
			.blockFirst(STREAM_TIMEOUT);
		if (complete == null) {
			throw new IllegalStateException("the reply stream ended without a final message");
		}
		var message = complete.getMessage();
		return new LlmMessageResponse(message, message.getContent(), complete.getUsage(), List.of());
	}

	private boolean usesNativeStructuredOutput(LlmMessageRequest request) {
		return NativeStructuredOutputSupportKt.shouldUseNativeStructuredOutput(this.nativeSupport, request);
	}

	// A sink that failed — a surface the client abandoned — must not kill the run's own
	// reply stream over it.
	private void publishQuietly(String delta) {
		try {
			if (this.scopeSink != null) {
				this.scopeSink.accept(delta);
			}
			else {
				this.registry.publish(this.processId, delta);
			}
		}
		catch (RuntimeException ignored) {
			// The run keeps its answer; only the live typing is lost.
		}
	}

}
