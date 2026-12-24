/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.scada;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The control room's served endpoints: the assembled snapshot, the drilled agent detail
 * and a goal's serving providers with their last plans. The static panel reads nothing
 * else — which is the POC's point: the room assembles from what admin-server already
 * serves, and adds no route to it.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class ControlRoomController {

	private final ControlRoomFeed feed;

	public ControlRoomController(ControlRoomFeed feed) {
		this.feed = feed;
	}

	@GetMapping("/api/control-room")
	public ControlRoomView controlRoom() {
		return this.feed.snapshot();
	}

	@GetMapping("/api/control-room/agent")
	public ControlRoomView.AgentDetail agent(@RequestParam("runtime") String runtime,
			@RequestParam("goal") String goal) {
		return this.feed.agentDetail(runtime, goal);
	}

	@GetMapping("/api/control-room/goal")
	public ControlRoomView.GoalDetail goal(@RequestParam("goal") String goal) {
		return this.feed.goalDetail(goal);
	}

}
