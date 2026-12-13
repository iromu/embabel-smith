/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.api.event.LlmRequestEvent;
import com.embabel.agent.api.event.LlmRetryEvent;
import com.embabel.agent.api.event.ReplanRequestedEvent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import org.iromu.embabel.smith.runtime.TestPacks;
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

@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
		"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
		"embabel.agent.platform.action-qos.default.max-attempts=1" })
@Import(RePlanEventConfiguration.class)
class RePlanEventRecordingIT {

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
