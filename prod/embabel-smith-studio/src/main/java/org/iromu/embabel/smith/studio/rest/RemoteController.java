/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.util.List;
import java.util.stream.Collectors;

import org.iromu.embabel.smith.runtime.remote.AdvertisedAction;
import org.iromu.embabel.smith.runtime.remote.BridgeState;
import org.iromu.embabel.smith.runtime.remote.ExecuteResult;
import org.iromu.embabel.smith.runtime.remote.RemoteActionBridge;
import org.iromu.embabel.smith.runtime.remote.RemoteBridge;
import org.iromu.embabel.smith.runtime.remote.RemoteBridges;
import org.iromu.embabel.smith.studio.rest.dto.ActionInfo;
import org.iromu.embabel.smith.studio.rest.dto.BridgeInfo;
import org.iromu.embabel.smith.studio.rest.dto.BridgesResponse;
import org.iromu.embabel.smith.studio.rest.dto.RemoteExecuteRequest;
import org.iromu.embabel.smith.studio.rest.dto.RemoteExecuteResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// This controller never starts a process and never accepts an address from a request — a name configuration does not define is refused before anything is contacted.
@RestController
public class RemoteController {

	private final List<RemoteBridge> bridges;

	private final List<String> malformedBridges;

	private final String mcpEndpoint;

	public RemoteController(@Value("${embabel-smith.studio.remote-bridges:}") String configuredBridges,
			@Value("${embabel-smith.studio.mcp-endpoint:}") String mcpEndpoint) {
		RemoteBridges.Parsed parsed = RemoteBridges.parse(configuredBridges);
		this.bridges = parsed.bridges();
		this.malformedBridges = parsed.malformed();
		this.mcpEndpoint = (mcpEndpoint == null || mcpEndpoint.isBlank()) ? null : mcpEndpoint.trim();
	}

	@GetMapping("/api/remote/bridges")
	public BridgesResponse bridges() {
		List<BridgeInfo> probed = this.bridges.stream().map(this::probe).toList();
		return new BridgesResponse(probed, this.malformedBridges, this.mcpEndpoint);
	}

	@PostMapping("/api/remote/execute")
	public RemoteExecuteResponse execute(@RequestBody RemoteExecuteRequest request) {
		String action = request.action();
		if (action == null || action.isBlank()) {
			return RemoteExecuteResponse.refused(request.bridge(), action, "No action named; pick one it advertises.");
		}
		RemoteBridge bridge = configuredAs(request.bridge());
		if (bridge == null) {
			return RemoteExecuteResponse.refused(request.bridge(), action, "No remote bridge named '" + request.bridge()
					+ "' is configured. Configured: " + configuredNames() + ".");
		}
		ExecuteResult result = new RemoteActionBridge(bridge).execute(action,
				(request.input() == null) ? "" : request.input());
		if (result.success()) {
			return RemoteExecuteResponse.executed(bridge.name(), action, result.urlProbed(), result.output());
		}
		if (result.status() != null) {
			return RemoteExecuteResponse.declined(bridge.name(), action, result.urlProbed(), result.status(),
					result.sidecarBody());
		}
		return RemoteExecuteResponse.unreachable(bridge.name(), action, result.urlProbed(), result.error());
	}

	private BridgeInfo probe(RemoteBridge bridge) {
		BridgeState state = new RemoteActionBridge(bridge).probe();
		List<ActionInfo> actions = state.actions().stream().map(RemoteController::toInfo).toList();
		return new BridgeInfo(state.name(), state.baseUrl(), state.urlProbed(), state.reachable(), state.reason(),
				actions);
	}

	private static ActionInfo toInfo(AdvertisedAction action) {
		return new ActionInfo(action.name(), action.description(), action.inputTypeNames(), action.singleUserInput());
	}

	private RemoteBridge configuredAs(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		for (RemoteBridge bridge : this.bridges) {
			if (bridge.name().equals(name.trim())) {
				return bridge;
			}
		}
		return null;
	}

	private String configuredNames() {
		if (this.bridges.isEmpty()) {
			return "none";
		}
		return this.bridges.stream().map(RemoteBridge::name).collect(Collectors.joining(", "));
	}

}
