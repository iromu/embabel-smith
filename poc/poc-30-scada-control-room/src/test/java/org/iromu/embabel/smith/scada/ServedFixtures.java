/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.scada;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The served shapes the POC reads, canned field-faithful to admin-server's records — the
 * tests pin the contract the feed parses, not a shape of its own choosing.
 */
final class ServedFixtures {

	private ServedFixtures() {
	}

	static final String RUNTIMES = """
			[{"identity":"rt-1","runtimeId":"rt-1","url":"http://127.0.0.1:18092","registeredVia":["MANUAL"],"reachable":true,"probedAt":"%s",
			  "inventory":{"name":"control-demo","goals":["briefDone","topicBrief"],"actions":["summarise"],
			   "models":["gpt-5","claude-sonnet-5"],"toolGroups":["web"],"skills":["briefDone","topicBrief"]}},
			 {"identity":"rt-2","runtimeId":null,"url":"http://127.0.0.1:18093","registeredVia":["SELF"],"reachable":false,"probedAt":"%s","inventory":null}]"""
		.formatted(Instant.now().toString(), Instant.now().toString());

	static final String METRICS = """
			{"samples":[],"runs":[],"tiles":{"eventsPerMinute":7,"activeRuns":2,"runtimesUp":1,"runtimesTotal":2,"failedLastHour":1},"asOf":"%s"}"""
		.formatted(Instant.now().toString());

	static final String SIGNALS = """
			[{"runtime":"rt-1","runId":"r-failed","goal":"briefDone","kind":"RUN_ERROR","detail":"the run errored: connection reset","tier":null,"at":"%s"}]"""
		.formatted(Instant.now().toString());

	static final String BOARDS = """
			[{"runtime":"rt-1","pulled":true,"asOf":"%s","runs":[
			 {"runId":"r-loop","goal":"briefDone","status":"RUNNING","startedAt":"%s","refusalReason":null},
			 {"runId":"r-ok","goal":"briefDone","status":"RUNNING","startedAt":"%s","refusalReason":null},
			 {"runId":"r-done","goal":"briefDone","status":"COMPLETED","startedAt":"%s","refusalReason":null}]}]"""
		.formatted(Instant.now().toString(), Instant.now().toString(), Instant.now().toString(),
				Instant.now().toString());

	static final String DASHBOARD = """
			{"agents":[
			 {"runtime":"rt-1","goal":"briefDone","reachable":true,"running":2,"completed":1,"failed":0,"lastRunAt":"%s","lastRunId":"r-ok"},
			 {"runtime":"rt-1","goal":"topicBrief","reachable":true,"running":0,"completed":0,"failed":1,"lastRunAt":null,"lastRunId":null},
			 {"runtime":"rt-2","goal":"briefDone","reachable":false,"running":0,"completed":0,"failed":1,"lastRunAt":null,"lastRunId":null}
			],"runtimesUp":1,"runtimesTotal":2,"activeRuns":2,"asOf":"%s"}"""
		.formatted(Instant.now().toString(), Instant.now().toString());

	static String flow(int steps, long elapsedMillis, boolean repeatedStep) {
		StringBuilder names = new StringBuilder();
		for (int i = 0; i < steps; i++) {
			String name = repeatedStep && i < ControlRoomFeed.LOOP_REPEAT_CAP ? "retry" : "step" + i;
			if (i > 0) {
				names.append(',');
			}
			names.append("{\"name\":\"")
				.append(name)
				.append("\",\"state\":\"completed\",\"startMillis\":")
				.append(i * 1000L)
				.append(",\"endMillis\":")
				.append(i * 1000L + 500L)
				.append('}');
		}
		return """
				{"runId":"r","goal":"briefDone","status":"RUNNING","steps":[%s],"completedSteps":%d,"planStepCount":%d,"elapsedMillis":%d,"signals":[],"live":false,"eventsLastMinute":0,"lastEventAt":null}"""
			.formatted(names, steps, steps, elapsedMillis);
	}

	static String flaps(int flips, boolean recent) {
		Instant base = recent ? Instant.now() : Instant.now().minus(1, ChronoUnit.DAYS);
		StringBuilder body = new StringBuilder("[");
		for (int i = 0; i < flips; i++) {
			if (i > 0) {
				body.append(',');
			}
			body.append("{\"at\":\"")
				.append(base.minusSeconds(i * 60L))
				.append("\",\"reachable\":")
				.append(i % 2 == 0)
				.append('}');
		}
		return body.append(']').toString();
	}

	static Map<String, String> fleetRoutes() {
		Map<String, String> routes = new LinkedHashMap<>();
		routes.put("/api/admin/runtimes", RUNTIMES);
		routes.put("/api/admin/metrics", METRICS);
		routes.put("/api/admin/signals", SIGNALS);
		routes.put("/api/admin/runs", BOARDS);
		routes.put("/api/admin/dashboard", DASHBOARD);
		routes.put("/api/admin/runtimes/rt-1/runs/r-loop/flow", flow(13, 30_000L, false));
		routes.put("/api/admin/runtimes/rt-1/runs/r-ok/flow", flow(5, 30_000L, false));
		routes.put("/api/admin/runtimes/rt-1/transitions", flaps(4, true));
		routes.put("/api/admin/runtimes/rt-2/transitions", flaps(6, false));
		return routes;
	}

}
