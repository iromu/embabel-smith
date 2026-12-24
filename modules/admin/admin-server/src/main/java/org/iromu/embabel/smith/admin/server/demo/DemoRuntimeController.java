/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.demo;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.admin.client.RunEntry;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The demo mode's served surface: the same contracts a real runtime answers — the
 * platform introspection, the run listing and its recorded steps, and the buffered event
 * stream — under a `/demo` prefix, so the admin server can register the script as one of
 * its own and watch it through the real path.
 *
 * @author Ivan Rodriguez
 */
@RestController
@ConditionalOnProperty(prefix = "embabel-smith.admin", name = "demo.enabled", havingValue = "true")
@RequestMapping("/demo")
public class DemoRuntimeController {

	private final DemoRunScript script;

	public DemoRuntimeController(DemoRunScript script) {
		this.script = script;
	}

	@GetMapping("/api/v1/platform-info")
	public Map<String, String> platformInfo() {
		return Map.of("name", DemoRunScript.RUNTIME_ID);
	}

	@GetMapping("/api/v1/platform-info/goals")
	public List<Map<String, String>> goals() {
		return List.of(Map.of("name", DemoRunScript.GOAL), Map.of("name", "neverRunGoal"));
	}

	@GetMapping("/api/v1/platform-info/actions")
	public List<Map<String, String>> actions() {
		return DemoRunScript.actions().stream().map((action) -> Map.of("name", action)).toList();
	}

	@GetMapping("/api/v1/platform-info/models")
	public List<Map<String, String>> models() {
		return List.of();
	}

	@GetMapping("/api/v1/platform-info/tool-groups")
	public List<Map<String, String>> toolGroups() {
		return List.of();
	}

	@GetMapping("/a2a/.well-known/agent.json")
	public Map<String, List<Map<String, String>>> agentCard() {
		return Map.of("skills", List.of());
	}

	@GetMapping("/api/admin/runs")
	public List<RunEntry> runs() {
		return this.script.listing();
	}

	@GetMapping("/api/admin/runs/{runId}/steps")
	public List<DemoRunScript.DemoStep> steps(@PathVariable("runId") String runId) {
		return this.script.stepsFor(runId);
	}

	@GetMapping("/events/process/{runId}")
	public SseEmitter events(@PathVariable("runId") String runId) {
		if (!this.script.knows(runId)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		SseEmitter emitter = new SseEmitter(600_000L);
		Thread thread = new Thread(() -> streamTo(emitter, runId), "demo-sse-" + runId);
		thread.setDaemon(true);
		thread.start();
		return emitter;
	}

	private void streamTo(SseEmitter emitter, String runId) {
		try {
			this.script.stream(runId, (json) -> send(emitter, json));
		}
		catch (RuntimeException ex) {
			// A client that went away ends the stream here; nothing to repair.
		}
		try {
			emitter.complete();
		}
		catch (RuntimeException ex) {
			// The disconnect raced the completion; the emitter is already done.
		}
	}

	private static void send(SseEmitter emitter, String json) {
		try {
			emitter.send(SseEmitter.event().name("agent-process-event").data(json));
		}
		catch (IOException | IllegalStateException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
