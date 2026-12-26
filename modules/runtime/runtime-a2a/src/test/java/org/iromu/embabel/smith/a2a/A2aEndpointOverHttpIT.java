/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.a2a.server.AgentCardHandler;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceStore;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A trace record here also proves this module's handler serves /a2a — the library's own
 * writes none.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = A2aTestApplication.class,
		properties = { "spring.main.web-application-type=SERVLET", "embabel-smith.a2a.enabled=true",
				"OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=sk-a2a-test",
				"OPENAI_CUSTOM_MODELS=a2a-test-model", "embabel.models.default-llm=a2a-test-model",
				// A source that resolves to nothing: the run fails, records, and answers.
				"embabel-smith.source=folder:/tmp/embabel-smith-a2a-absent", "embabel-smith.trust-tier=HIGH", })
class A2aEndpointOverHttpIT {

	private static final Path TRACE_DIR = createTraceDir();

	@LocalServerPort
	private int port;

	@Autowired
	private ApplicationContext context;

	@Autowired
	private TraceStore traceStore;

	@DynamicPropertySource
	static void traceDir(DynamicPropertyRegistry registry) {
		registry.add("embabel-smith.trace-dir", TRACE_DIR::toString);
	}

	@Test
	void theEndpointIsRegisteredOnceUnderThePathTheLibraryRegisters() {
		// A second card handler would register the same mapping and fail the boot with an
		// ambiguous mapping, so the fact that this context came up at all is
		// load-bearing.
		assertThat(this.context.getBeanNamesForType(AgentCardHandler.class)).hasSize(1);
		assertThat(rpc("""
				{"jsonrpc":"2.0","id":1,"method":"tasks/get","params":{"id":"no-such-run","historyLength":0}}""")
			.body()).contains("-32001");
	}

	@Test
	void aSendRequestRunsAndAnswersWithATaskWhoseIdTheTraceStoreKnows() {
		HttpResponse<String> response = rpc("""
				{"jsonrpc":"2.0","id":1,"method":"message/send","params":{"message":{"role":"user","kind":"message",\
				"messageId":"m-1","parts":[{"kind":"text","text":"summarize it"}]}}}""");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("\"kind\":\"task\"").contains("\"state\":\"failed\"");
		String taskId = taskId(response.body());
		assertThat(this.traceStore.read().records()).extracting(TraceRecord::runId).contains(taskId);
		assertThat(this.traceStore.read().records()).filteredOn((record) -> record.runId().equals(taskId))
			.singleElement()
			.satisfies((record) -> {
				// The tier is the endpoint's configured one, so a policy block stays
				// distinguishable from a bad spec.
				assertThat(record.trustTier()).isEqualTo("high");
				assertThat(record.input()).isEqualTo("summarize it");
			});
	}

	@Test
	void twoServedRequestsLeaveTwoEntriesNamingSourceGoalTierAndOutcome() {
		int before = this.traceStore.read().records().size();

		String first = taskId(rpc(send("m-20", "explainDone")).body());
		String second = taskId(rpc(send("m-21", "explainDone")).body());

		assertThat(first).isNotEqualTo(second);

		List<TraceRecord> served = this.traceStore.read()
			.records()
			.subList(before, this.traceStore.read().records().size());

		assertThat(served).as("one record per served request").hasSize(2);
		assertThat(served).extracting(TraceRecord::runId).contains(first, second);
		assertThat(served).allSatisfy((record) -> {
			assertThat(record.source().uri()).isEqualTo("folder:/tmp/embabel-smith-a2a-absent");
			assertThat(record.goal()).isEqualTo("explainDone");
			assertThat(record.trustTier()).isEqualTo("high");
			assertThat(record.success()).as("the outcome of a run against an absent source").isFalse();
		});
	}

	@Test
	void aTaskReadBackByIdCarriesTheRunErrorAsItsStatusMessage() {
		String taskId = taskId(rpc("""
				{"jsonrpc":"2.0","id":1,"method":"message/send","params":{"message":{"role":"user","kind":"message",\
				"messageId":"m-2","parts":[{"kind":"text","text":"go"}]}}}""").body());

		HttpResponse<String> response = rpc(
				"{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tasks/get\",\"params\":{\"id\":\"" + taskId
						+ "\",\"historyLength\":0}}");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("\"id\":\"" + taskId + "\"")
			.contains("does not exist")
			.contains("\"state\":\"failed\"");
	}

	/**
	 * The facade no longer fails on an omitted primitive-backed field: the request
	 * reaches the handler and is answered with the task's error, as the well-formed
	 * request is.
	 */
	@Test
	void omittingThePrimitiveBackedHistoryLengthReachesTheHandlerAndAnswersWithATaskError() {
		HttpResponse<String> withField = rpc(
				"{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tasks/get\",\"params\":{\"id\":\"no-such-run\","
						+ "\"historyLength\":0}}");
		HttpResponse<String> withoutField = rpc(
				"{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tasks/get\",\"params\":{\"id\":\"no-such-run\"}}");

		assertThat(withField.statusCode()).as("with the field the request reaches the handler").isEqualTo(200);
		assertThat(withoutField.statusCode()).as("omitted, the handler still answers").isEqualTo(200);
		assertThat(withoutField.body()).contains("-32001").contains("No run recorded with task id no-such-run");
	}

	@Test
	void cancellingAFinishedTaskRefusesOverTheWire() {
		String taskId = taskId(rpc("""
				{"jsonrpc":"2.0","id":1,"method":"message/send","params":{"message":{"role":"user","kind":"message",\
				"messageId":"m-3","parts":[{"kind":"text","text":"go"}]}}}""").body());

		HttpResponse<String> response = rpc(
				"{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tasks/cancel\",\"params\":{\"id\":\"" + taskId + "\"}}");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("was not cancelled").contains("synchronous");
	}

	@Test
	void aMethodTheFacadeDoesNotDispatchAnswersWithAMethodNotFoundError() {
		// tasks/list has no 0.3 method for the facade to route; 1.5.6 answers the client
		// with the JSON-RPC method-not-found error over HTTP 200, where the library used
		// to answer 500.
		HttpResponse<String> response = rpc("{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"tasks/list\",\"params\":{}}");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("\"code\":-32601").contains("Method not found");
	}

	/**
	 * A {@code message/send} envelope naming a goal, which is how this endpoint is asked
	 * for a specific one rather than whatever the source's single export happens to be.
	 */
	private static String send(String messageId, String goal) {
		return """
				{"jsonrpc":"2.0","id":1,"method":"message/send","params":{"message":{"role":"user","kind":"message",\
				"messageId":"%s","parts":[{"kind":"text","text":"go"}]},"metadata":{"goal":"%s"}}}"""
			.formatted(messageId, goal);
	}

	private HttpResponse<String> rpc(String body) {
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/a2a"))
				.header("Content-Type", "application/json")
				.header("Accept", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body))
				.build();
			return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static String taskId(String json) {
		int start = json.indexOf("\"id\":\"");
		if (start < 0) {
			throw new AssertionError("no task id in " + json);
		}
		int from = start + "\"id\":\"".length();
		return json.substring(from, json.indexOf('"', from));
	}

	private static Path createTraceDir() {
		try {
			return Files.createTempDirectory("embabel-smith-a2a-http-test-");
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
