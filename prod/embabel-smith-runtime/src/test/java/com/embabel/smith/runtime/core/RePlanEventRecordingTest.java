/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.LlmRequestEvent;
import com.embabel.agent.api.event.LlmRetryEvent;
import com.embabel.agent.api.event.ReplanRequestedEvent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.smith.runtime.TestPacks;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A re-plan request and a platform retry are events a run raises and never says, and this
 * module's listener is on the channel that carries them.
 *
 * <p>
 * <b>The channel, and how it is proven rather than assumed.</b>
 * {@code AgentPlatformConfiguration.eventListener(List<AgenticEventListener>)} composes
 * every {@code AgenticEventListener} bean in the context and
 * {@code ProcessContext.onProcessEvent} fans every process event out to that composite,
 * so a bean of ours is reached by every process the booted platform runs. That is
 * asserted, not taken on trust: a second listener registered by this class through a
 * {@code @TestConfiguration} counts what it is handed during a real run, and the run of a
 * pack whose step does execute has to show it at least one event. A listener that never
 * fired would otherwise report "no re-plan request" as though that were a finding about
 * the run.
 *
 * <p>
 * <b>Why the retry line is the one a live run can prove.</b> A re-plan request is made by
 * a tool an action calls — {@code ReplanningTool} or {@code ConditionalReplanningTool} —
 * and no offline run calls one, so the request half is shown by handing the listener the
 * event the platform's own {@code SimpleAgentProcess.handleReplanRequest} publishes, and
 * the channel's liveness is shown by the run. A retry needs no such help: the platform's
 * attempt counter publishes {@code LlmRetryEvent} itself, and a step whose model call
 * fails is exactly what an offline run is.
 *
 * <p>
 * <b>What this cannot establish.</b> That a real re-plan request reaches the listener
 * end-to-end. Nothing offline asks for one — it takes a model choosing to call a
 * replanning tool — so that leg is a live-run observation, and the case below says which
 * half it settles.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
		"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
		"embabel.agent.platform.action-qos.default.max-attempts=1" })
@Import(RePlanEventConfiguration.class)
class RePlanEventRecordingTest {

	/** The prefix of the line a re-plan request becomes. */
	private static final String REPLAN_LINE = "re-plan requested:";

	/** The prefix of the line a platform retry becomes. */
	private static final String RETRY_LINE = "llm retry:";

	/** Serves 404 on a random port so the model call fails fast instead of hanging. */
	private static volatile com.sun.net.httpserver.HttpServer fakeEndpoint;

	private static synchronized com.sun.net.httpserver.HttpServer fakeEndpoint() throws IOException {
		if (fakeEndpoint == null) {
			com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer
				.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				byte[] body = "not found".getBytes();
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(404, body.length);
				try (OutputStream os = exchange.getResponseBody()) {
					os.write(body);
				}
			});
			server.start();
			fakeEndpoint = server;
		}
		return fakeEndpoint;
	}

	@AfterAll
	static void stopFakeEndpoint() {
		if (fakeEndpoint != null) {
			fakeEndpoint.stop(0);
		}
	}

	/** Points the model endpoint at the fake server, overriding any ambient endpoint. */
	@DynamicPropertySource
	static void fakeEndpointUrl(DynamicPropertyRegistry registry) {
		registry.add("OPENAI_CUSTOM_BASE_URL", () -> {
			try {
				return "http://127.0.0.1:" + fakeEndpoint().getAddress().getPort() + "/v1";
			}
			catch (IOException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	@Autowired
	private AgentPlatform platform;

	@Autowired
	private RePlanEvents rePlanEvents;

	@Autowired
	private Probe probe;

	@Test
	void theBootedPlatformFansItsProcessEventsToAListenerOfOurs(@TempDir Path tmp) throws Exception {
		this.rePlanEvents.reset();
		this.probe.seen.clear();

		RuntimeCore core = new RuntimeCore(this.platform);
		core.run(core.ingest(TestPacks.resolve(TestPacks.library(tmp, "extract"))), "briefDone", "a topic", null,
				TrustTier.STANDARD);

		assertThat(this.probe.seen)
			.as("the platform fans every process event to every listener bean,"
					+ " so the recorder of ours in the same context was reached too")
			.isNotEmpty();
		assertThat(this.rePlanEvents.lines())
			.as("a step whose model call failed is retried by the platform's own attempt counter, and that is the"
					+ " slow-step a run report otherwise leaves unexplained")
			.anyMatch((line) -> line.startsWith(RETRY_LINE));
		assertThat(this.rePlanEvents.lines())
			.as("nothing offline asks for a new plan, so the absence is said as an absence")
			.noneMatch((line) -> line.startsWith(REPLAN_LINE));
	}

	@Test
	void eachEventItKeepsBecomesItsOwnLine() {
		RePlanEvents events = new RePlanEvents();
		AgentProcess process = Mockito.mock(AgentProcess.class);
		LlmRequestEvent<?> request = Mockito.mock(LlmRequestEvent.class);
		Mockito.when(request.getAgentProcess()).thenReturn(process);

		events.onProcessEvent(new ReplanRequestedEvent(process, "the skill's own criteria are not met yet"));
		events.onProcessEvent(new LlmRetryEvent(request, new IllegalStateException("endpoint unreachable"), 3, 10,
				Duration.ofMillis(400)));

		List<String> lines = events.lines();
		assertThat(lines).hasSize(2);
		assertThat(lines.get(0)).startsWith(REPLAN_LINE)
			.contains("the skill's own criteria are not met yet")
			.contains("blacklisted")
			.contains("canRerun");
		assertThat(lines.get(1)).startsWith(RETRY_LINE).contains("3 of 10").contains("endpoint unreachable");
		assertThat(events.isEmpty()).isFalse();
		assertThat(events.describe()).endsWith("\n");
	}

	/**
	 * The second listener, registered the way a host registers its own, whose only job is
	 * to say whether the fan-out is live. It is deliberately not the class under test:
	 * proof that the channel works has to come from something other than the recorder
	 * whose silence is being read.
	 */
	@TestConfiguration
	static class ProbeConfiguration {

		@Bean
		Probe probe() {
			return new Probe();
		}

	}

	/** A listener that remembers everything, as the platform's own listeners do. */
	static final class Probe implements AgenticEventListener {

		private final List<AgentProcessEvent> seen = new CopyOnWriteArrayList<>();

		@Override
		public void onProcessEvent(AgentProcessEvent event) {
			this.seen.add(event);
		}

	}

}
