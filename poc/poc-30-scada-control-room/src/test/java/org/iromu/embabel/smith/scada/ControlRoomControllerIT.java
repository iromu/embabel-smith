/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.scada;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ControlRoomControllerIT {

	private static final HttpServer stub;

	static {
		try {
			stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			ServedFixtures.fleetRoutes().forEach((path, body) -> stub.createContext(path, (exchange) -> {
				byte[] out = body.getBytes(StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(200, out.length);
				exchange.getResponseBody().write(out);
				exchange.close();
			}));
			stub.start();
		}
		catch (Exception ex) {
			throw new ExceptionInInitializerError(ex);
		}
	}

	@DynamicPropertySource
	static void adminBaseUrl(DynamicPropertyRegistry registry) {
		registry.add("scada.admin.base-url", () -> "http://127.0.0.1:" + stub.getAddress().getPort());
	}

	@AfterAll
	static void stopStub() {
		stub.stop(0);
	}

	@LocalServerPort
	private int port;

	@Test
	void theEndpointServesTheAssembledControlRoom() throws Exception {
		HttpResponse<String> response = HttpClient.newHttpClient()
			.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/api/control-room"))
				.GET()
				.build(), HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode view = JsonMapper.builder().build().readTree(response.body());
		assertThat(view.path("degraded").asBoolean()).isFalse();
		assertThat(view.path("tiles").path("eventsPerMinute").asInt()).isEqualTo(7);
		assertThat(view.path("alarms").size()).isEqualTo(3);
		assertThat(view.path("runtimes").size()).isEqualTo(2);
		assertThat(view.path("agents").size()).isEqualTo(3);
		assertThat(view.path("agents").get(0).path("goal").asText()).isEqualTo("briefDone");
		assertThat(view.path("asOf").asText()).isNotBlank();
	}

	@Test
	void theAgentEndpointDrillsOneAgentIntoInventoryAndPlan() throws Exception {
		HttpResponse<String> response = HttpClient.newHttpClient()
			.send(HttpRequest
				.newBuilder(URI
					.create("http://127.0.0.1:" + this.port + "/api/control-room/agent?runtime=rt-1&goal=briefDone"))
				.GET()
				.build(), HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode detail = JsonMapper.builder().build().readTree(response.body());
		assertThat(detail.path("platform").asText()).isEqualTo("control-demo");
		assertThat(detail.path("models").size()).isEqualTo(2);
		assertThat(detail.path("lastRun").path("runId").asText()).isEqualTo("r-ok");
		assertThat(detail.path("lastRun").path("steps").size()).isEqualTo(5);
	}

	@Test
	void theGoalEndpointCarriesEveryProvidersPlan() throws Exception {
		HttpResponse<String> response = HttpClient.newHttpClient()
			.send(HttpRequest
				.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/api/control-room/goal?goal=briefDone"))
				.GET()
				.build(), HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode goal = JsonMapper.builder().build().readTree(response.body());
		assertThat(goal.path("providers").size()).isEqualTo(2);
		assertThat(goal.path("providers").get(0).path("lastRun").path("runId").asText()).isEqualTo("r-ok");
		assertThat(goal.path("providers").get(1).path("lastRun").isNull()).isTrue();
	}

}
