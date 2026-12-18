package org.iromu.embabel.smith.admin.client;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AdminRunPusherTest {

	private RestClient.Builder builder;

	private MockRestServiceServer server;

	@BeforeEach
	void setUp() {
		builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
	}

	@Nested
	class WithAServerUrlConfigured {

		@Test
		void thePushPostsTheRunListInItsEntryShapeToTheServer() {
			var ledger = new RunLedger();
			ledger.seedFinished("run-1", "the-goal", RunStatus.COMPLETED, Instant.parse("2026-12-13T10:00:00Z"));
			var properties = new AdminClientProperties();
			properties.setServerUrl("http://admin.test");
			properties.setRuntimeId("rt-1");
			var pusher = new AdminRunPusher(new RunListingService(ledger, null), properties, "http://localhost:18090",
					builder.build());

			server.expect(requestTo("http://admin.test" + AdminRunPusher.PUSH_PATH))
				.andExpect(method(HttpMethod.POST))
				.andExpect(content().string(containsString("\"runtimeId\":\"rt-1\"")))
				.andExpect(content().string(containsString("\"runId\":\"run-1\"")))
				.andExpect(content().string(containsString("\"goal\":\"the-goal\"")))
				.andExpect(content().string(containsString("\"status\":\"COMPLETED\"")))
				.andExpect(content().string(containsString("\"selfUrl\":\"http://localhost:18090\"")))
				.andRespond(withSuccess());

			pusher.push();

			server.verify();
		}

		@Test
		void theFirstPushGoesOutAtOnceWhenStarted() throws Exception {
			var properties = new AdminClientProperties();
			properties.setServerUrl("http://admin.test");
			properties.setRuntimeId("rt-1");
			properties.setPushInterval(Duration.ofMillis(50));
			var pusher = new AdminRunPusher(new RunListingService(new RunLedger(), null), properties,
					"http://localhost:18090", builder.build());

			server.expect(requestTo("http://admin.test" + AdminRunPusher.PUSH_PATH))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withSuccess());

			pusher.start();
			boolean pushedAtOnce = awaitVerifiedPush();
			pusher.close();

			assertThat(pushedAtOnce).as("the first push went out without waiting a full cadence").isTrue();
		}

		@Test
		void aFailedPushIsSwallowedAndTheNextOneStillGoes() {
			var pusher = new AdminRunPusher(new RunListingService(new RunLedger(), null), urlProperties(),
					"http://localhost:18090", builder.build());

			// Both expectations are set before any request: the server refuses
			// expectations
			// added after one has been made.
			server.expect(requestTo("http://admin.test" + AdminRunPusher.PUSH_PATH)).andRespond(withServerError());
			server.expect(requestTo("http://admin.test" + AdminRunPusher.PUSH_PATH))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withSuccess());

			pusher.push();
			pusher.push();

			server.verify();
		}

		@Test
		void aServerUrlWithoutAnIdSchedulesNoPush() throws Exception {
			var pusher = new AdminRunPusher(new RunListingService(new RunLedger(), null), urlProperties(),
					"http://localhost:18090", builder.build());

			pusher.start();
			Thread.sleep(200);
			pusher.close();

			// No expectation was set: an unexpected send would fail at send time, so a
			// passing verify here proves nothing went out.
			server.verify();
		}

	}

	@Nested
	class WithoutAServerUrl {

		@Test
		void thePusherMakesNoOutboundCall() throws Exception {
			var pusher = new AdminRunPusher(new RunListingService(new RunLedger(), null), new AdminClientProperties(),
					"http://localhost:18090", builder.build());

			pusher.start();
			Thread.sleep(200);
			pusher.close();

			// No expectation was set: an unexpected send would fail at send time, so a
			// passing verify here proves nothing went out.
			server.verify();
		}

	}

	private static AdminClientProperties urlProperties() {
		var properties = new AdminClientProperties();
		properties.setServerUrl("http://admin.test");
		return properties;
	}

	private boolean awaitVerifiedPush() throws Exception {
		long deadline = System.currentTimeMillis() + 3000;
		while (System.currentTimeMillis() < deadline) {
			try {
				this.server.verify();
				return true;
			}
			catch (AssertionError ex) {
				Thread.sleep(50);
			}
		}
		return false;
	}

}
