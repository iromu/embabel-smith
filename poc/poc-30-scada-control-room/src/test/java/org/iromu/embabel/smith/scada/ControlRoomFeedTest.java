/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.scada;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import static org.assertj.core.api.Assertions.assertThat;

class ControlRoomFeedTest {

	private HttpServer stub;

	@AfterEach
	void stopStub() {
		if (this.stub != null) {
			this.stub.stop(0);
		}
	}

	private ControlRoomFeed feedServedBy(Map<String, String> routes) throws Exception {
		this.stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		routes.forEach((path, body) -> this.stub.createContext(path, (exchange) -> {
			// A null body answers 404: HttpServer matches contexts by longest prefix, so
			// a
			// removed route would otherwise be answered by its parent path's context.
			if (body == null) {
				exchange.sendResponseHeaders(404, -1);
				exchange.close();
				return;
			}
			byte[] out = body.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, out.length);
			exchange.getResponseBody().write(out);
			exchange.close();
		}));
		this.stub.start();
		return new ControlRoomFeed("http://127.0.0.1:" + this.stub.getAddress().getPort());
	}

	@Nested
	class OnTheCannedFleet {

		@Test
		void theSnapshotCarriesTheServedTilesStripAndFailureAlarm() throws Exception {
			ControlRoomView view = feedServedBy(ServedFixtures.fleetRoutes()).snapshot();

			assertThat(view.degraded()).isFalse();
			assertThat(view.tiles()).isEqualTo(new ControlRoomView.Tiles(7, 2, 1, 2, 1));
			assertThat(view.runtimes()).extracting(ControlRoomView.RuntimeStrip::identity)
				.containsExactly("rt-1", "rt-2");
			assertThat(view.runtimes().get(0).reachable()).isTrue();
			assertThat(view.runtimes().get(1).reachable()).isFalse();
			assertThat(view.alarms()).anySatisfy((ControlRoomView.Alarm alarm) -> {
				assertThat(alarm.severity()).isEqualTo("FAILURE");
				assertThat(alarm.kind()).isEqualTo("RUN_ERROR");
			});
		}

		@Test
		void theDerivedAlarmsFireInSeverityOrder() throws Exception {
			ControlRoomView view = feedServedBy(ServedFixtures.fleetRoutes()).snapshot();

			assertThat(view.alarms()).extracting(ControlRoomView.Alarm::severity)
				.containsExactly("FAILURE", "LOOP", "FLAP");
			assertThat(view.alarms()).anySatisfy((ControlRoomView.Alarm alarm) -> {
				assertThat(alarm.kind()).isEqualTo("LOOP_STEPS");
				assertThat(alarm.runId()).isEqualTo("r-loop");
			});
			assertThat(view.alarms()).anySatisfy((ControlRoomView.Alarm alarm) -> {
				assertThat(alarm.kind()).isEqualTo("FLAPPING");
				assertThat(alarm.runtime()).isEqualTo("rt-1");
			});
		}

		@Test
		void aHealthyFiveStepRunRaisesNothing() throws Exception {
			ControlRoomView view = feedServedBy(ServedFixtures.fleetRoutes()).snapshot();

			assertThat(view.alarms())
				.noneSatisfy((ControlRoomView.Alarm alarm) -> assertThat(alarm.runId()).isEqualTo("r-ok"));
		}

		@Test
		void theAgentDetailCarriesTheInventoryAndTheLastRunsPlan() throws Exception {
			ControlRoomView.AgentDetail detail = feedServedBy(ServedFixtures.fleetRoutes()).agentDetail("rt-1",
					"briefDone");

			assertThat(detail.platform()).isEqualTo("control-demo");
			assertThat(detail.models()).containsExactly("gpt-5", "claude-sonnet-5");
			assertThat(detail.toolGroups()).containsExactly("web");
			assertThat(detail.lastRun()).isNotNull();
			assertThat(detail.lastRun().runId()).isEqualTo("r-ok");
			assertThat(detail.lastRun().steps()).hasSize(5);
			assertThat(detail.degradedReason()).isNull();
		}

		@Test
		void theGoalDetailCarriesEveryProvidersLastPlan() throws Exception {
			ControlRoomView.GoalDetail goal = feedServedBy(ServedFixtures.fleetRoutes()).goalDetail("briefDone");

			assertThat(goal.providers()).hasSize(2);
			assertThat(goal.providers().get(0).runtime()).isEqualTo("rt-1");
			assertThat(goal.providers().get(0).platform()).isEqualTo("control-demo");
			assertThat(goal.providers().get(0).running()).isEqualTo(2);
			assertThat(goal.providers().get(0).lastRun().runId()).isEqualTo("r-ok");
			assertThat(goal.providers().get(0).lastRun().steps()).hasSize(5);
			assertThat(goal.providers().get(1).reachable()).isFalse();
			assertThat(goal.providers().get(1).lastRun()).isNull();
			assertThat(goal.degradedReason()).isNull();
		}

		@Test
		void anUnknownGoalCarriesNoProviders() throws Exception {
			ControlRoomView.GoalDetail goal = feedServedBy(ServedFixtures.fleetRoutes()).goalDetail("nope");

			assertThat(goal.providers()).isEmpty();
			assertThat(goal.degradedReason()).isNull();
		}

		@Test
		void anAgentThatNeverRanCarriesNoPlan() throws Exception {
			ControlRoomView.AgentDetail detail = feedServedBy(ServedFixtures.fleetRoutes()).agentDetail("rt-1",
					"topicBrief");

			assertThat(detail.lastRun()).isNull();
			assertThat(detail.skills()).contains("topicBrief");
		}

		@Test
		void theSnapshotCarriesTheDashboardAgentsAsRuntimeGoalPairs() throws Exception {
			ControlRoomView view = feedServedBy(ServedFixtures.fleetRoutes()).snapshot();

			assertThat(view.agents()).hasSize(3);
			assertThat(view.agents()).anySatisfy((ControlRoomView.Agent agent) -> {
				assertThat(agent.runtime()).isEqualTo("rt-1");
				assertThat(agent.goal()).isEqualTo("briefDone");
				assertThat(agent.running()).isEqualTo(2);
				assertThat(agent.completed()).isEqualTo(1);
			});
			assertThat(view.agents()).anySatisfy((ControlRoomView.Agent agent) -> {
				assertThat(agent.runtime()).isEqualTo("rt-2");
				assertThat(agent.reachable()).isFalse();
			});
		}

	}

	@Nested
	class OnDerivedSuspicion {

		@Test
		void aRepeatedStepNameRaisesALoopAlarm() throws Exception {
			Map<String, String> routes = ServedFixtures.fleetRoutes();
			routes.put("/api/admin/runtimes/rt-1/runs/r-loop/flow", ServedFixtures.flow(5, 30_000L, true));
			ControlRoomView view = feedServedBy(routes).snapshot();

			assertThat(view.alarms()).anySatisfy((ControlRoomView.Alarm alarm) -> {
				assertThat(alarm.kind()).isEqualTo("LOOP_REPEAT");
				assertThat(alarm.detail()).contains("retry");
			});
			assertThat(view.alarms())
				.noneSatisfy((ControlRoomView.Alarm alarm) -> assertThat(alarm.kind()).isEqualTo("LOOP_STEPS"));
		}

		@Test
		void aLongDwellRaisesALoopAlarm() throws Exception {
			Map<String, String> routes = ServedFixtures.fleetRoutes();
			routes.put("/api/admin/runtimes/rt-1/runs/r-loop/flow", ServedFixtures.flow(5, 600_001L, false));
			ControlRoomView view = feedServedBy(routes).snapshot();

			assertThat(view.alarms())
				.anySatisfy((ControlRoomView.Alarm alarm) -> assertThat(alarm.kind()).isEqualTo("LOOP_DWELL"));
		}

		@Test
		void oldFlipsRaiseNoFlapAlarm() throws Exception {
			Map<String, String> routes = ServedFixtures.fleetRoutes();
			routes.put("/api/admin/runtimes/rt-1/transitions", ServedFixtures.flaps(6, false));
			ControlRoomView view = feedServedBy(routes).snapshot();

			assertThat(view.alarms())
				.noneSatisfy((ControlRoomView.Alarm alarm) -> assertThat(alarm.kind()).isEqualTo("FLAPPING"));
		}

	}

	@Nested
	class WhenTheFeedDies {

		@Test
		void anUnreachableAdminDegradesTheAgentDetailInsteadOfFailing() {
			ControlRoomView.AgentDetail detail = new ControlRoomFeed("http://127.0.0.1:9").agentDetail("rt-1",
					"briefDone");

			assertThat(detail.degradedReason()).isNotBlank();
			assertThat(detail.platform()).isNull();
			assertThat(detail.actions()).isEmpty();
			assertThat(detail.lastRun()).isNull();
		}

		@Test
		void anUnreachableAdminDegradesTheSnapshotInsteadOfFailing() {
			ControlRoomView view = new ControlRoomFeed("http://127.0.0.1:9").snapshot();

			assertThat(view.degraded()).isTrue();
			assertThat(view.degradedReason()).isNotBlank();
			assertThat(view.tiles()).isNull();
			assertThat(view.alarms()).isEmpty();
			assertThat(view.runtimes()).isEmpty();
			assertThat(view.agents()).isEmpty();
		}

		@Test
		void aMissingPerRuntimeEndpointDegradesOnlyItsOwnStage() throws Exception {
			Map<String, String> routes = ServedFixtures.fleetRoutes();
			routes.put("/api/admin/runtimes/rt-1/transitions", null);
			ControlRoomView view = feedServedBy(routes).snapshot();

			assertThat(view.degraded()).isTrue();
			assertThat(view.degradedReason()).contains("rt-1");
			assertThat(view.tiles()).isNotNull();
			assertThat(view.alarms())
				.noneSatisfy((ControlRoomView.Alarm alarm) -> assertThat(alarm.kind()).isEqualTo("FLAPPING"));
		}

	}

}
