/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.streaming;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.api.tool.callback.ToolCallInspector;
import com.embabel.agent.core.Usage;
import com.embabel.agent.spi.loop.LlmMessageRequest;
import com.embabel.agent.spi.loop.LlmMessageResponse;
import com.embabel.agent.spi.loop.NativeStructuredOutputRequest;
import com.embabel.agent.spi.loop.RequestAwareLlmMessageSender;
import com.embabel.agent.spi.loop.streaming.LlmInferenceStreamEvent;
import com.embabel.agent.spi.loop.streaming.LlmMessageStreamer;
import com.embabel.chat.Message;
import com.embabel.chat.MessageRole;
import com.embabel.common.ai.autoconfig.NativeStructuredOutputCapability;
import com.embabel.common.ai.autoconfig.NativeSupport;
import com.embabel.common.ai.model.NativeStructuredOutputMode;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// The sender's contract with the run above it: the reply it returns is the one the blocking
// call would have returned — message, text, usage — while the tokens travel to the registry
// on the way. Everything else it does is fall back: a broken stream, a native structured
// output request, or a stream that never completes all end in the delegate's blocking call.
class StreamingPublishingMessageSenderTest {

	private static final Usage USAGE = new Usage(null, null, null, null, null, null);

	@Test
	void theTokensReachTheRegistryAndTheReplyIsTheAggregatedOne() {
		var registry = new TokenDeltaRegistry();
		var heard = new CopyOnWriteArrayList<String>();
		registry.register("proc-1", heard::add);
		var reply = new Assistant("Hello world");
		var sender = sender(registry, "proc-1", streamer(Flux.just(new LlmInferenceStreamEvent.Content("Hello"),
				new LlmInferenceStreamEvent.Content(" world"), new LlmInferenceStreamEvent.Complete(reply, USAGE))));

		var response = sender.call(List.of(new Assistant("hi")), List.of());

		assertThat(heard).containsExactly("Hello", " world");
		assertThat(response.getMessage()).isSameAs(reply);
		assertThat(response.getTextContent()).isEqualTo("Hello world");
		assertThat(response.getUsage()).isSameAs(USAGE);
	}

	@Test
	void aThreadScopeHearsTheTokensWhenTheProcessHasNoSink() {
		var registry = new TokenDeltaRegistry();
		var heard = new CopyOnWriteArrayList<String>();
		var reply = new Assistant("Hello world");
		var sender = new StreamingPublishingMessageSender(new FakeDelegate(null),
				streamer(Flux.just(new LlmInferenceStreamEvent.Content("Hello"),
						new LlmInferenceStreamEvent.Content(" world"),
						new LlmInferenceStreamEvent.Complete(reply, USAGE))),
				"proc-1", registry, null, heard::add);

		var response = sender.call(List.of(), List.of());

		assertThat(heard).containsExactly("Hello", " world");
		assertThat(response.getMessage()).isSameAs(reply);
		// The keyed path stayed silent: the process never registered a sink of its own.
		assertThat(registry.hasSink("proc-1")).isFalse();
	}

	@Test
	void aBrokenStreamFallsBackToTheBlockingCall() {
		var registry = new TokenDeltaRegistry();
		var heard = new CopyOnWriteArrayList<String>();
		registry.register("proc-1", heard::add);
		var delegate = new FakeDelegate(
				new LlmMessageResponse(new Assistant("blocking"), "blocking", USAGE, List.of()));
		var sender = new StreamingPublishingMessageSender(delegate,
				streamer(Flux.concat(Flux.just(new LlmInferenceStreamEvent.Content("partial")),
						Flux.error(new IllegalStateException("the stream broke")))),
				"proc-1", registry, null, null);

		var response = sender.call(List.of(), List.of());

		// The tokens that did arrive were published, and the run still got its answer.
		assertThat(heard).containsExactly("partial");
		assertThat(delegate.calls).hasSize(1);
		assertThat(response.getTextContent()).isEqualTo("blocking");
	}

	@Test
	void aStreamThatNeverCompletesFallsBackToTheBlockingCall() {
		var registry = new TokenDeltaRegistry();
		registry.register("proc-1", delta -> {
		});
		var delegate = new FakeDelegate(
				new LlmMessageResponse(new Assistant("blocking"), "blocking", USAGE, List.of()));
		// An empty flux completes without a final message — the same dead end as an
		// error.
		var sender = new StreamingPublishingMessageSender(delegate, streamer(Flux.empty()), "proc-1", registry, null,
				null);

		var response = sender.call(List.of(), List.of());

		assertThat(delegate.calls).hasSize(1);
		assertThat(response.getTextContent()).isEqualTo("blocking");
	}

	@Test
	void nativeStructuredOutputKeepsTheBlockingCall() {
		var registry = new TokenDeltaRegistry();
		registry.register("proc-1", delta -> {
		});
		var delegate = new FakeDelegate(
				new LlmMessageResponse(new Assistant("blocking"), "blocking", USAGE, List.of()));
		var streamed = new ArrayList<Boolean>();
		var streamer = new LlmMessageStreamer() {
			@Override
			public Flux<String> stream(List<? extends Message> messages, List<? extends Tool> tools,
					List<? extends ToolCallInspector> inspectors) {
				streamed.add(Boolean.TRUE);
				return Flux.empty();
			}

			@Override
			public Flux<LlmInferenceStreamEvent> streamInference(List<? extends Message> messages,
					List<? extends Tool> tools) {
				streamed.add(Boolean.TRUE);
				return Flux.empty();
			}
		};
		var sender = new StreamingPublishingMessageSender(delegate, streamer, "proc-1", registry,
				nativeSupport(Boolean.TRUE), null);
		var request = new LlmMessageRequest(List.of(), List.of(), nativeRequest(NativeStructuredOutputMode.ENABLED));

		var response = sender.call(request);

		assertThat(streamed).isEmpty();
		assertThat(delegate.calls).hasSize(1);
		assertThat(response.getTextContent()).isEqualTo("blocking");
	}

	@Test
	void aStructuredRequestTheModelAnswersPromptBoundStillStreams() {
		// A model without native structured output makes the delegate answer the schema
		// through the prompt — an ordinary messages-and-tools call the stream carries.
		var registry = new TokenDeltaRegistry();
		registry.register("proc-1", delta -> {
		});
		var reply = new Assistant("{\"content\":\"Hello\"}");
		var sender = new StreamingPublishingMessageSender(new FakeDelegate(null),
				streamer(Flux.just(new LlmInferenceStreamEvent.Content("{\"content\":"),
						new LlmInferenceStreamEvent.Complete(reply, USAGE))),
				"proc-1", registry, nativeSupport(Boolean.FALSE), null);
		var request = new LlmMessageRequest(List.of(), List.of(), nativeRequest(NativeStructuredOutputMode.DEFAULT));

		var response = sender.call(request);

		assertThat(response.getMessage()).isSameAs(reply);
	}

	@Test
	void aSinkThatFailsDoesNotKillTheReply() {
		var registry = new TokenDeltaRegistry();
		registry.register("proc-1", delta -> {
			throw new IllegalStateException("the surface went away");
		});
		var reply = new Assistant("Hello world");
		var sender = sender(registry, "proc-1", streamer(Flux.just(new LlmInferenceStreamEvent.Content("Hello"),
				new LlmInferenceStreamEvent.Complete(reply, USAGE))));

		var response = sender.call(List.of(), List.of());

		assertThat(response.getMessage()).isSameAs(reply);
	}

	private static StreamingPublishingMessageSender sender(TokenDeltaRegistry registry, String processId,
			LlmMessageStreamer streamer) {
		return new StreamingPublishingMessageSender(new FakeDelegate(null), streamer, processId, registry, null, null);
	}

	private static NativeStructuredOutputRequest nativeRequest(NativeStructuredOutputMode mode) {
		var request = mock(NativeStructuredOutputRequest.class);
		when(request.getNativeStructuredOutputMode()).thenReturn(mode);
		return request;
	}

	private static NativeSupport nativeSupport(Boolean supported) {
		return new NativeSupport(new NativeStructuredOutputCapability(supported, null, null, null, Map.of()));
	}

	private static LlmMessageStreamer streamer(Flux<LlmInferenceStreamEvent> events) {
		return new LlmMessageStreamer() {
			@Override
			public Flux<String> stream(List<? extends Message> messages, List<? extends Tool> tools,
					List<? extends ToolCallInspector> inspectors) {
				return Flux.empty();
			}

			@Override
			public Flux<LlmInferenceStreamEvent> streamInference(List<? extends Message> messages,
					List<? extends Tool> tools) {
				return events;
			}
		};
	}

	private record Assistant(String content) implements Message {

		@Override
		public MessageRole getRole() {
			return MessageRole.ASSISTANT;
		}

		@Override
		public String getContent() {
			return content;
		}

		@Override
		public Instant getTimestamp() {
			return Instant.EPOCH;
		}

	}

	private static final class FakeDelegate implements RequestAwareLlmMessageSender {

		private final List<LlmMessageRequest> calls = new ArrayList<>();

		private final LlmMessageResponse canned;

		FakeDelegate(LlmMessageResponse canned) {
			this.canned = canned;
		}

		@Override
		public LlmMessageResponse call(LlmMessageRequest request) {
			this.calls.add(request);
			return this.canned;
		}

		@Override
		public LlmMessageResponse call(List<? extends Message> messages, List<? extends Tool> tools) {
			return call(new LlmMessageRequest(messages, tools));
		}

	}

}
