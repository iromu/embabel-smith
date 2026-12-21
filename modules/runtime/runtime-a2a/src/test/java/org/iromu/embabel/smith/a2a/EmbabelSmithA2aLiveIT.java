/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.JsonNode;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = A2aTestApplication.class,
		properties = { "embabel-smith.a2a.enabled=true", "spring.main.web-application-type=SERVLET", })
@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
class EmbabelSmithA2aLiveIT {

	private static final Path TRACE_DIR = createTempDir("embabel-smith-a2a-live-trace-");

	private static final Path LIBRARY = A2aTestPacks.library(createTempDir("embabel-smith-a2a-live-lib-"),
			A2aTestPacks.EXTRACT, A2aTestPacks.EXPLAIN);

	@LocalServerPort
	private int port;

	@DynamicPropertySource
	static void endpoint(DynamicPropertyRegistry registry) {
		registry.add("embabel-smith.trace-dir", TRACE_DIR::toString);
		registry.add("embabel-smith.source", () -> "folder:" + LIBRARY);
	}

	@Test
	void sendMessageRunsTheGoalAndAnswersACompletedTaskCarryingTheOutputAsAnArtifact() {
		HttpResponse<String> response = new A2aClient(this.port).rpc("""
				{"jsonrpc":"2.0","id":1,"method":"message/send","params":{"message":{"role":"user","kind":"message",\
				"messageId":"live-1","parts":[{"kind":"text","text":"Explain how a coffee machine works"}]},\
				"metadata":{"goal":"briefDone"}}}""");

		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode task = A2aClient.json(response.body()).path("result");
		assertThat(task.path("kind").asText()).isEqualTo("task");
		assertThat(task.path("status").path("state").asText())
			.as("the run failed with: %s", task.path("status").path("message"))
			.isEqualTo("completed");
		assertThat(task.path("artifacts").get(0).path("parts").get(0).path("text").asText()).isNotBlank();
	}

	@Test
	void sendStreamingMessageRunsTheGoalAndClosesWithATerminalCompletedStatusUpdate() {
		HttpResponse<String> response = new A2aClient(this.port).streaming("""
				{"jsonrpc":"2.0","id":2,"method":"message/stream","params":{"message":{"role":"user","kind":"message",\
				"messageId":"live-2","parts":[{"kind":"text","text":"Explain how a coffee machine works"}]},\
				"metadata":{"goal":"briefDone"}}}""");

		List<String> events = A2aClient.events(response.body());
		assertThat(events).isNotEmpty();
		JsonNode first = A2aClient.json(events.get(0)).path("result");
		assertThat(first.path("kind").asText()).isEqualTo("task");
		assertThat(first.path("status").path("state").asText())
			.as("the run failed with: %s", first.path("status").path("message"))
			.isEqualTo("completed");
		JsonNode last = A2aClient.json(events.get(events.size() - 1)).path("result");
		assertThat(last.path("kind").asText()).isEqualTo("status-update");
		assertThat(last.path("final").asBoolean()).isTrue();
		assertThat(last.path("status").path("state").asText()).isEqualTo("completed");
	}

	@Test
	void theCardAdvertisesTheCapabilitiesAndGoalsTheSurfaceActuallyServes() {
		HttpResponse<String> response = new A2aClient(this.port)
			.get("/" + A2aConfiguration.ENDPOINT_PATH + "/.well-known/agent.json");

		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode card = A2aClient.json(response.body());
		assertThat(card.path("capabilities").path("streaming").asBoolean())
			.as("the card claims streaming, which the message/stream test above proves")
			.isTrue();
		assertThat(card.path("capabilities").path("pushNotifications").asBoolean()).isFalse();
		assertThat(card.path("capabilities").path("stateTransitionHistory").asBoolean()).isFalse();
		assertThat(advertisedSkillNames(card)).containsExactlyInAnyOrder("briefDone", "explainDone");
	}

	@Test
	void theSecondAdvertisedGoalRunsLiveAndItsTaskReadsBackCompletedWithTheArtifact() {
		HttpResponse<String> sent = new A2aClient(this.port).rpc("""
				{"jsonrpc":"2.0","id":3,"method":"message/send","params":{"message":{"role":"user","kind":"message",\
				"messageId":"live-3","parts":[{"kind":"text","text":"Explain how a coffee machine works"}]},\
				"metadata":{"goal":"explainDone"}}}""");

		assertThat(sent.statusCode()).isEqualTo(200);
		JsonNode task = A2aClient.json(sent.body()).path("result");
		assertThat(task.path("status").path("state").asText())
			.as("the run failed with: %s", task.path("status").path("message"))
			.isEqualTo("completed");
		assertThat(task.path("artifacts").get(0).path("parts").get(0).path("text").asText()).isNotBlank();

		HttpResponse<String> read = new A2aClient(this.port)
			.rpc("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tasks/get\",\"params\":{\"id\":\""
					+ task.path("id").asText() + "\",\"historyLength\":0}}");

		assertThat(read.statusCode()).isEqualTo(200);
		JsonNode stored = A2aClient.json(read.body()).path("result");
		assertThat(stored.path("status").path("state").asText()).isEqualTo("completed");
		assertThat(stored.path("artifacts").get(0).path("parts").get(0).path("text").asText()).isNotBlank();
	}

	private static List<String> advertisedSkillNames(JsonNode card) {
		List<String> advertised = new ArrayList<>();
		card.path("skills").forEach((skill) -> advertised.add(skill.path("name").asText()));
		return advertised;
	}

	private static Path createTempDir(String prefix) {
		try {
			return Files.createTempDirectory(prefix);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
