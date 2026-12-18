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

import com.embabel.agent.a2a.server.AgentCardHandler;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import tools.jackson.databind.JsonNode;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = A2aTestApplication.class,
		properties = { "embabel-smith.a2a.enabled=true", "spring.main.web-application-type=SERVLET",
				"OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=sk-a2a-test",
				"OPENAI_CUSTOM_MODELS=a2a-test-model", "embabel.models.default-llm=a2a-test-model",
				"embabel-smith.trust-tier=STANDARD", })
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class A2aAgentCardIT {

	private static final Path TRACE_DIR = createTempDir("embabel-smith-a2a-card-trace-");

	private static final Path LIBRARY = A2aTestPacks.library(createTempDir("embabel-smith-a2a-card-lib-"),
			A2aTestPacks.EXTRACT, A2aTestPacks.EXPLAIN);

	@LocalServerPort
	private int port;

	@Autowired
	private ApplicationContext context;

	@DynamicPropertySource
	static void endpoint(DynamicPropertyRegistry registry) {
		registry.add("embabel-smith.trace-dir", TRACE_DIR::toString);
		registry.add("embabel-smith.source", () -> "folder:" + LIBRARY);
	}

	@Test
	void theEnabledContextRegistersExactlyOneAgentCardHandler() {
		assertThat(this.context.getBeanNamesForType(AgentCardHandler.class))
			.as("card handlers registered in the enabled context")
			.singleElement()
			.satisfies((name) -> assertThat(name).isEqualTo("sourceDerivedAgentCardHandler"));
	}

	/**
	 * The card's structural claims in one golden document: the goal list, the skill
	 * shape, the protocol version and the library's defaults. Compared as trees, not
	 * bytes: the contract is fields and values, not whitespace or key order. The
	 * ephemeral port is the document's only non-deterministic part; both sides normalize
	 * it to a placeholder. What the golden records is deliberate, not dropped: a no-code
	 * goal's tags and examples are empty (they belong to @Agent on a Java class), and
	 * protocolVersion is the library's 0.3.0 while the specification has moved to 1.0.
	 */
	@Test
	@Order(1)
	void theCardDocumentMatchesTheGoldenFixture() throws Exception {
		String live = cardBody().replace("127.0.0.1:" + this.port, "127.0.0.1:<port>");
		Path golden = Path.of(A2aAgentCardIT.class.getResource("/golden/agent-card.json").toURI());

		assertThat(A2aClient.json(live)).as("agent-card.json").isEqualTo(A2aClient.json(Files.readString(golden)));
	}

	@Test
	void theCardUrlNamesThePathTheEndpointActuallyAcceptsPostsOn() {
		String url = card().path("url").asText();

		assertThat(url).isEqualTo("http://127.0.0.1:" + this.port + "/a2a");
		// Not just a string: posting to the url the card hands a client is answered.
		HttpResponse<String> response = new A2aClient(this.port).rpc("""
				{"jsonrpc":"2.0","id":1,"method":"tasks/get","params":{"id":"no-such-run","historyLength":0}}""");
		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("-32001");
	}

	// The client's Accept header is application/json here, and the page still answers:
	// the root renders the card for a person, whatever the header says.
	@Test
	void theRootRendersTheCardAsAPageAHumanCanRead() {
		HttpResponse<String> response = new A2aClient(this.port).get("/");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.headers().firstValue("Content-Type")).contains("text/html");
		assertThat(response.body()).contains("<h1>default-agent-platform</h1>")
			.contains("Default Agent Platform")
			.contains("<strong>briefDone</strong>")
			.contains("The topic brief has been extracted")
			.contains("<strong>explainDone</strong>")
			.contains("A complete explanation has been produced")
			.contains("/a2a/.well-known/agent.json");
	}

	@Test
	void discoveryIsServedAtTheLibrarysPathAndAlsoAtTheSpecificationSection8Point2PathButNotAtTheServerRoot() {
		A2aClient client = new A2aClient(this.port);

		assertThat(client.get("/a2a/.well-known/agent.json").statusCode()).isEqualTo(200);
		// Embabel 1.5.5 registered section 8.2's filename under the endpoint's path too.
		assertThat(client.get("/a2a/.well-known/agent-card.json").statusCode())
			.as("section 8.2's filename under this endpoint's path")
			.isEqualTo(200);
		assertThat(client.get("/.well-known/agent-card.json").statusCode()).as("section 8.2's path at the server root")
			.isEqualTo(404);
	}

	@Test
	@Order(2)
	void twoRunsOfTheSameSourceLeaveOneSkillPerGoalOnTheCard() {
		for (int run = 1; run <= 2; run++) {
			HttpResponse<String> response = new A2aClient(this.port)
				.rpc("""
						{"jsonrpc":"2.0","id":%d,"method":"message/send","params":{"message":{"role":"user","kind":"message",\
						"messageId":"m-%d","parts":[{"kind":"text","text":"go"}]},"metadata":{"goal":"noSuchGoal"}}}
						"""
					.formatted(run, run));
			assertThat(response.statusCode()).isEqualTo(200);
			assertThat(A2aClient.json(response.body()).path("result").path("status").path("state").asText())
				.as("the run deploys the source, then fails at goal selection")
				.isEqualTo("failed");
		}

		JsonNode card = card();

		assertThat(advertisedNames(card)).containsExactlyInAnyOrder("briefDone", "explainDone");
		assertThat(card.path("skills")).as("no duplicate skill per run").hasSize(2);
	}

	private List<String> advertisedNames(JsonNode card) {
		List<String> advertised = new ArrayList<>();
		card.path("skills").forEach((skill) -> advertised.add(skill.path("name").asText()));
		return advertised;
	}

	private JsonNode card() {
		return A2aClient.json(cardBody());
	}

	private String cardBody() {
		HttpResponse<String> response = new A2aClient(this.port)
			.get("/" + A2aConfiguration.ENDPOINT_PATH + "/.well-known/agent.json");
		assertThat(response.statusCode()).isEqualTo(200);
		return response.body();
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
