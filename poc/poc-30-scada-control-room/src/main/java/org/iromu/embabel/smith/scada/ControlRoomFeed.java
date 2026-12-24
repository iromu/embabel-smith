/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.scada;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The control room's aggregation: one snapshot reads the admin-server's served endpoints
 * and derives the alarms the served surface does not carry — a run past a step cap, a
 * repeated step, a long dwell, a flapping reachability — and one drilled agent assembles
 * its runtime's inventory with its last run's plan. Every stage degrades on its own, so a
 * dead feed reads as a dead feed and never as an empty room.
 *
 * @author Ivan Rodriguez
 */
public class ControlRoomFeed {

	// The suspicion caps are the POC's constants, not rulings: a product version tunes
	// them against measured fleet behaviour, and the served data already carries
	// everything they read.
	static final int LOOP_STEP_CAP = 12;

	static final int LOOP_REPEAT_CAP = 3;

	static final long LOOP_DWELL_MILLIS = 600_000L;

	static final int FLAP_COUNT = 4;

	static final Duration FLAP_WINDOW = Duration.ofMinutes(10);

	private static final List<String> SEVERITIES = List.of("FAILURE", "LOOP", "FLAP");

	private final String baseUrl;

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

	private final JsonMapper json = JsonMapper.builder().build();

	public ControlRoomFeed(String baseUrl) {
		this.baseUrl = baseUrl;
	}

	public ControlRoomView snapshot() {
		List<String> degraded = new ArrayList<>();
		ControlRoomView.Tiles tiles = this.fetchTiles(degraded);
		List<ControlRoomView.RuntimeStrip> runtimes = this.fetchRuntimes(degraded);
		List<ControlRoomView.Alarm> alarms = new ArrayList<>(this.fetchFailureAlarms(degraded));
		for (ControlRoomView.RuntimeStrip strip : runtimes) {
			alarms.addAll(this.fetchFlapAlarms(strip, degraded));
		}
		alarms.addAll(this.fetchLoopAlarms(degraded));
		alarms.sort(Comparator.comparingInt((ControlRoomView.Alarm alarm) -> SEVERITIES.indexOf(alarm.severity())));
		List<ControlRoomView.Agent> agents = this.fetchAgents(degraded);
		String reason = degraded.isEmpty() ? null : String.join("; ", degraded);
		return new ControlRoomView(Instant.now(), !degraded.isEmpty(), reason, tiles, List.copyOf(alarms),
				List.copyOf(runtimes), List.copyOf(agents));
	}

	public ControlRoomView.AgentDetail agentDetail(String runtime, String goal) {
		List<String> degraded = new ArrayList<>();
		JsonNode entry = this.findMatch(this.getJsonOrNull("/api/admin/runtimes", degraded),
				(node) -> runtime.equals(node.path("identity").asText()));
		JsonNode agent = this.findMatch(this.getJsonOrNull("/api/admin/dashboard", degraded).path("agents"),
				(node) -> runtime.equals(node.path("runtime").asText()) && goal.equals(node.path("goal").asText()));
		JsonNode inventory = entry.path("inventory");
		ControlRoomView.AgentRun lastRun = this.lastRun(runtime, agent, degraded);
		return new ControlRoomView.AgentDetail(runtime, goal, textOf(entry.path("url")),
				boolOf(entry.path("reachable")), textOf(inventory.path("name")), textList(inventory.path("actions")),
				textList(inventory.path("models")), textList(inventory.path("toolGroups")),
				textList(inventory.path("skills")), lastRun, degraded.isEmpty() ? null : String.join("; ", degraded));
	}

	public ControlRoomView.GoalDetail goalDetail(String goal) {
		List<String> degraded = new ArrayList<>();
		JsonNode runtimes = this.getJsonOrNull("/api/admin/runtimes", degraded);
		List<ControlRoomView.Provider> providers = new ArrayList<>();
		for (JsonNode agent : this.getJsonOrNull("/api/admin/dashboard", degraded).path("agents")) {
			if (!goal.equals(agent.path("goal").asText())) {
				continue;
			}
			String runtime = agent.path("runtime").asText();
			JsonNode entry = this.findMatch(runtimes, (node) -> runtime.equals(node.path("identity").asText()));
			JsonNode inventory = entry.path("inventory");
			providers.add(new ControlRoomView.Provider(runtime, textOf(entry.path("url")),
					boolOf(entry.path("reachable")), textOf(inventory.path("name")), agent.path("running").asInt(),
					agent.path("completed").asInt(), agent.path("failed").asInt(), textOf(agent.path("lastRunAt")),
					this.lastRun(runtime, agent, degraded)));
		}
		return new ControlRoomView.GoalDetail(goal, List.copyOf(providers),
				degraded.isEmpty() ? null : String.join("; ", degraded));
	}

	private ControlRoomView.AgentRun lastRun(String runtime, JsonNode agent, List<String> degraded) {
		String runId = textOf(agent.path("lastRunId"));
		if (runId == null) {
			return null;
		}
		JsonNode flow = this
			.getJsonOrNull("/api/admin/runtimes/" + encode(runtime) + "/runs/" + encode(runId) + "/flow", degraded);
		List<ControlRoomView.AgentStep> steps = new ArrayList<>();
		for (JsonNode step : flow.path("steps")) {
			steps.add(new ControlRoomView.AgentStep(step.path("name").asText(), step.path("state").asText(),
					longOf(step.path("startMillis")), longOf(step.path("endMillis"))));
		}
		return new ControlRoomView.AgentRun(runId, textOf(flow.path("status")), List.copyOf(steps));
	}

	// Jackson 3's MissingNode reports isNull() as false, so an absent field reached
	// through chained path() calls must be checked with isMissingNode() as well.
	private static String textOf(JsonNode node) {
		return (node.isMissingNode() || node.isNull()) ? null : node.asText();
	}

	private static Boolean boolOf(JsonNode node) {
		return (node.isMissingNode() || node.isNull()) ? null : node.asBoolean();
	}

	private static Long longOf(JsonNode node) {
		return (node.isMissingNode() || node.isNull()) ? null : node.asLong();
	}

	private JsonNode getJsonOrNull(String path, List<String> degraded) {
		try {
			return this.getJson(path);
		}
		catch (IOException ex) {
			degraded.add(path + ": " + ex.getMessage());
			return this.json.getNodeFactory().nullNode();
		}
	}

	private JsonNode findMatch(JsonNode array, Predicate<JsonNode> match) {
		for (JsonNode node : array) {
			if (match.test(node)) {
				return node;
			}
		}
		return this.json.getNodeFactory().nullNode();
	}

	private static List<String> textList(JsonNode array) {
		List<String> values = new ArrayList<>();
		for (JsonNode value : array) {
			values.add(value.asText());
		}
		return List.copyOf(values);
	}

	private List<ControlRoomView.Agent> fetchAgents(List<String> degraded) {
		try {
			List<ControlRoomView.Agent> agents = new ArrayList<>();
			for (JsonNode agent : this.getJson("/api/admin/dashboard").path("agents")) {
				JsonNode lastRunAt = agent.path("lastRunAt");
				agents.add(new ControlRoomView.Agent(agent.path("runtime").asText(), agent.path("goal").asText(),
						agent.path("reachable").asBoolean(), agent.path("running").asInt(),
						agent.path("completed").asInt(), agent.path("failed").asInt(),
						lastRunAt.isNull() ? null : lastRunAt.asText()));
			}
			return agents;
		}
		catch (IOException ex) {
			degraded.add("dashboard: " + ex.getMessage());
			return List.of();
		}
	}

	private ControlRoomView.Tiles fetchTiles(List<String> degraded) {
		try {
			JsonNode tiles = this.getJson("/api/admin/metrics").path("tiles");
			return new ControlRoomView.Tiles(tiles.path("eventsPerMinute").asInt(), tiles.path("activeRuns").asInt(),
					tiles.path("runtimesUp").asInt(), tiles.path("runtimesTotal").asInt(),
					tiles.path("failedLastHour").asInt());
		}
		catch (IOException ex) {
			degraded.add("metrics: " + ex.getMessage());
			return null;
		}
	}

	private List<ControlRoomView.RuntimeStrip> fetchRuntimes(List<String> degraded) {
		try {
			List<ControlRoomView.RuntimeStrip> strips = new ArrayList<>();
			for (JsonNode entry : this.getJson("/api/admin/runtimes")) {
				JsonNode reachable = entry.path("reachable");
				JsonNode probed = entry.path("probedAt");
				strips.add(new ControlRoomView.RuntimeStrip(entry.path("identity").asText(),
						reachable.isNull() ? null : reachable.asBoolean(),
						probed.isNull() ? null : Instant.parse(probed.asText()), entry.path("url").asText()));
			}
			return strips;
		}
		catch (IOException ex) {
			degraded.add("registry: " + ex.getMessage());
			return List.of();
		}
	}

	private List<ControlRoomView.Alarm> fetchFailureAlarms(List<String> degraded) {
		try {
			List<ControlRoomView.Alarm> alarms = new ArrayList<>();
			for (JsonNode signal : this.getJson("/api/admin/signals")) {
				alarms.add(new ControlRoomView.Alarm("FAILURE", signal.path("kind").asText(),
						signal.path("detail").asText(), signal.path("runtime").asText(),
						signal.path("runId").asText()));
			}
			return alarms;
		}
		catch (IOException ex) {
			degraded.add("signals: " + ex.getMessage());
			return List.of();
		}
	}

	private List<ControlRoomView.Alarm> fetchLoopAlarms(List<String> degraded) {
		List<ControlRoomView.Alarm> alarms = new ArrayList<>();
		try {
			for (JsonNode board : this.getJson("/api/admin/runs")) {
				String identity = board.path("runtime").asText();
				for (JsonNode run : board.path("runs")) {
					if (!"RUNNING".equals(run.path("status").asText())) {
						continue;
					}
					String runId = run.path("runId").asText();
					JsonNode flow = this
						.getJson("/api/admin/runtimes/" + encode(identity) + "/runs/" + encode(runId) + "/flow");
					alarms.addAll(this.loopAlarms(identity, runId, flow));
				}
			}
			return alarms;
		}
		catch (IOException ex) {
			degraded.add("runs: " + ex.getMessage());
			return alarms;
		}
	}

	private List<ControlRoomView.Alarm> loopAlarms(String identity, String runId, JsonNode flow) {
		List<ControlRoomView.Alarm> alarms = new ArrayList<>();
		JsonNode steps = flow.path("steps");
		if (steps.size() > LOOP_STEP_CAP) {
			alarms.add(new ControlRoomView.Alarm("LOOP", "LOOP_STEPS",
					"the run served " + steps.size() + " steps while running (cap " + LOOP_STEP_CAP + ")", identity,
					runId));
		}
		Map<String, Integer> names = new HashMap<>();
		for (JsonNode step : steps) {
			names.merge(step.path("name").asText(), 1, Integer::sum);
		}
		for (Map.Entry<String, Integer> name : names.entrySet()) {
			if (name.getValue() >= LOOP_REPEAT_CAP) {
				alarms
					.add(new ControlRoomView.Alarm("LOOP", "LOOP_REPEAT", "the step '" + name.getKey() + "' was served "
							+ name.getValue() + " times in one run (cap " + LOOP_REPEAT_CAP + ")", identity, runId));
				break;
			}
		}
		long elapsed = flow.path("elapsedMillis").asLong();
		if (elapsed > LOOP_DWELL_MILLIS) {
			alarms.add(new ControlRoomView.Alarm(
					"LOOP", "LOOP_DWELL", "the run has been running for " + Duration.ofMillis(elapsed).toMinutes()
							+ " minutes (dwell cap " + Duration.ofMillis(LOOP_DWELL_MILLIS).toMinutes() + ")",
					identity, runId));
		}
		return alarms;
	}

	private List<ControlRoomView.Alarm> fetchFlapAlarms(ControlRoomView.RuntimeStrip strip, List<String> degraded) {
		try {
			Instant cutoff = Instant.now().minus(FLAP_WINDOW);
			int recent = 0;
			for (JsonNode transition : this
				.getJson("/api/admin/runtimes/" + encode(strip.identity()) + "/transitions")) {
				if (Instant.parse(transition.path("at").asText()).isAfter(cutoff)) {
					recent++;
				}
			}
			if (recent < FLAP_COUNT) {
				return List.of();
			}
			return List.of(new ControlRoomView.Alarm("FLAP", "FLAPPING", "the runtime flipped its reachability "
					+ recent + " times in the last " + FLAP_WINDOW.toMinutes() + " minutes", strip.identity(), null));
		}
		catch (IOException ex) {
			degraded.add("transitions for " + strip.identity() + ": " + ex.getMessage());
			return List.of();
		}
	}

	private JsonNode getJson(String path) throws IOException {
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(this.baseUrl + path))
				.timeout(Duration.ofSeconds(5))
				.GET()
				.build();
			HttpResponse<String> response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				throw new IOException("HTTP " + response.statusCode() + " for " + path);
			}
			return this.json.readTree(response.body());
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted reading " + path, ex);
		}
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

}
