/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.sun.net.httpserver.HttpServer;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The subagent composition end to end: a two-pack source ingests, the target pack
 * registers as a named agent, the composing step's model call carries the subagent tool,
 * and a run asking the composing goal routes through the target's goal. The endpoint is
 * scripted — the first turn answers with a tool call for the subagent, the second is the
 * target agent's own call, the third the composing agent's closing turn — so every hop
 * the composition makes is a request the stub saw.
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_API_KEY=stub-key", "OPENAI_CUSTOM_MODELS=stub-model",
		"embabel.models.default-llm=stub-model",
		// One attempt, so a canned answer the client rejects is a test failure and not
		// ten attempts with exponential backoff.
		"embabel.agent.platform.models.openai.custom.max-attempts=1",
		"embabel.agent.platform.models.openai.custom.backoff-millis=1",
		"embabel.agent.platform.action-qos.default.max-attempts=1" })
class SubagentCompositionIT {

	/** The name the composing step declares and the target pack registers under. */
	private static final String SUBAGENT = "target";

	/**
	 * The arguments the scripted model passes the subagent tool; each fixture sets the
	 * shape its step declares.
	 */
	private static volatile String TOOL_ARGUMENTS;

	/** The UserInput-shaped tool call the direct-binding fixture scripts. */
	private static final String USER_INPUT_ARGUMENTS = "{\"content\": \"do the target work\"}";

	/**
	 * The declared-type-shaped tool call the dynamic-consuming fixture scripts: a value
	 * of the type's shape.
	 */
	private static final String BRIEF_ARGUMENTS = "{\"topic\": \"the quarterly earnings brief\", \"urgency\": \"critical\"}";

	/** The scripted answer of the target agent's step, as its dynamic output type. */
	private static final String TARGET_NOTE = "{\"note\": \"the target did the work\"}";

	/** The scripted closing answer of the composing step, as its dynamic output type. */
	private static final String HANDOFF_LOG = "{\"log\": \"the adventure is logged\"}";

	/**
	 * The tool description both the by-name {@code Subagent} and the smith-built
	 * delegating tool carry: the one string on the wire that only the offered tool could
	 * have written.
	 */
	private static final String TOOL_DESCRIPTION = "Delegate to agent 'target'";

	/** The stubbed endpoint, started on the first request for its port. */
	private static volatile HttpServer stubEndpoint;

	/** Every request body the stub answered, in order. */
	private static final List<String> REQUEST_BODIES = Collections.synchronizedList(new ArrayList<>());

	/** How many completions the stub has handed out, indexing the scripted responses. */
	private static final AtomicInteger SERVED = new AtomicInteger();

	private static synchronized HttpServer stubEndpoint() throws IOException {
		if (stubEndpoint == null) {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				String body = readFully(exchange.getRequestBody());
				REQUEST_BODIES.add(body);
				byte[] response = scriptedResponse(SERVED.getAndIncrement()).getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(200, response.length);
				try (OutputStream out = exchange.getResponseBody()) {
					out.write(response);
				}
			});
			server.start();
			stubEndpoint = server;
		}
		return stubEndpoint;
	}

	/**
	 * The scripted conversation: the composing agent calls the subagent tool, the tool
	 * drives the target agent (its own call is the second request), and the composing
	 * agent answers the follow-up carrying the tool result. Anything beyond the scripted
	 * strings is invention, so the responses are kept as flat as the pattern allows.
	 * @param index which turn this is, counted from the start of the test
	 * @return an OpenAI-compatible completion for that turn
	 */
	private static String scriptedResponse(int index) {
		if (index == 0) {
			String message = """
					"role":"assistant","content":"",\
					"tool_calls":[{"id":"call-1","type":"function",\
					"function":{"name":"%s","arguments":"%s"}}]
					""".formatted(SUBAGENT, TOOL_ARGUMENTS.replace("\"", "\\\""));
			return completion(message, "tool_calls");
		}
		String content = (index == 1) ? TARGET_NOTE : HANDOFF_LOG;
		return completion("\"role\":\"assistant\",\"content\":\"" + content.replace("\"", "\\\"") + "\"", "stop");
	}

	private static String completion(String message, String finishReason) {
		return """
				{"id":"chatcmpl-embabel-smith-stub","object":"chat.completion","created":1760000000,"model":"stub-model",\
				"choices":[{"index":0,"finish_reason":"%s","message":{%s}}],\
				"usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}
				"""
			.formatted(finishReason, message);
	}

	private static String readFully(InputStream in) throws IOException {
		return new String(in.readAllBytes(), StandardCharsets.UTF_8);
	}

	@AfterAll
	static void stopStubEndpoint() {
		if (stubEndpoint != null) {
			stubEndpoint.stop(0);
		}
	}

	@BeforeEach
	void rewindTheScript() {
		REQUEST_BODIES.clear();
		SERVED.set(0);
	}

	/**
	 * Points the endpoint at the stub. A dynamic property outranks the process
	 * environment, so an {@code OPENAI_CUSTOM_BASE_URL} this machine happens to carry
	 * cannot answer instead of the script.
	 */
	@DynamicPropertySource
	static void stubEndpointUrl(DynamicPropertyRegistry registry) {
		registry.add("OPENAI_CUSTOM_BASE_URL", () -> {
			try {
				return "http://127.0.0.1:" + stubEndpoint().getAddress().getPort() + "/v1";
			}
			catch (IOException couldNotBind) {
				throw new IllegalStateException(couldNotBind);
			}
		});
	}

	@Autowired
	private AgentPlatform platform;

	private RuntimeCore core() {
		return new RuntimeCore(this.platform);
	}

	@Test
	void theTargetPackDeploysAsANamedAgentAtIngest(@TempDir Path tmp) throws Exception {
		ResolvedSpecSource resolved = compositionSource(tmp, SUBAGENT);

		core().ingest(resolved);

		assertThat(this.platform.agents()).extracting(Agent::getName).contains(SUBAGENT);
	}

	@Test
	void theComposingStepIsOfferedTheSubagentToolAndTheRunRoutesThroughTheTarget(@TempDir Path tmp) throws Exception {
		ResolvedSpecSource resolved = compositionSource(tmp, SUBAGENT);
		IngestedSource ingested = core().ingest(resolved);

		RunOutcome outcome = core().run(ingested, "composeDone", "ask the target", null, TrustTier.STANDARD);

		assertThat(outcome.success()).isTrue();
		assertThat(outcome.output()).contains("the adventure is logged");
		// The composing step's model call carries the subagent tool: the tool the
		// declaration built is offered under the name the step declared.
		assertThat(REQUEST_BODIES.get(0)).contains(TOOL_DESCRIPTION);
		// The run routes through the target's goal: the second request is the target
		// agent's own step call, carrying the input the tool call supplied.
		assertThat(REQUEST_BODIES.get(1)).contains("Target work").contains("do the target work");
		// The tool result rides the follow-up the composing agent answers.
		assertThat(REQUEST_BODIES.get(2)).contains("the target did the work");
	}

	@Test
	void aDeclaredDynamicConsumingTypePresentsItsPropertiesAndTheCallCarriesAValueOfThatShape(@TempDir Path tmp)
			throws Exception {
		ResolvedSpecSource resolved = dynamicConsumingSource(tmp);
		IngestedSource ingested = core().ingest(resolved);

		RunOutcome outcome = core().run(ingested, "composeDone", "brief the target", null, TrustTier.STANDARD);

		assertThat(outcome.success()).isTrue();
		assertThat(outcome.output()).contains("the adventure is logged");
		// The tool the declaration built presents the declared type's properties as its
		// argument schema: the composing step's model call carries them, and the
		// fixture's
		// prompts name neither, so only the schema could have put them there.
		assertThat(REQUEST_BODIES.get(0)).contains(TOOL_DESCRIPTION).contains("\"topic\"").contains("\"urgency\"");
		// The call carries a value of that shape, and it reaches the target's step under
		// the variable name the platform derives for the declared type.
		assertThat(REQUEST_BODIES.get(1)).contains("the quarterly earnings brief").contains("critical");
		// The tool result rides the follow-up the composing agent answers.
		assertThat(REQUEST_BODIES.get(2)).contains("the target did the work");
	}

	@Test
	void aSubagentNameNoPackCarriesIsNamedInTheReport(@TempDir Path tmp) throws Exception {
		ResolvedSpecSource resolved = compositionSource(tmp, "ghost");

		IngestedSource ingested = core().ingest(resolved);

		assertThat(ingested.report().lines())
			.anyMatch((line) -> line.contains("'ghost'") && line.contains("no pack of the source carries"));
	}

	/**
	 * The two-pack source: {@code compose} declares the subagent, {@code target} is the
	 * pack the name answers. Both steps leave dynamic output types, so both model calls
	 * are plain generations the stub can answer.
	 * @param tmp the test's temp directory
	 * @param subagent the name the composing step declares
	 * @return the resolved source over the two packs
	 */
	private ResolvedSpecSource compositionSource(Path tmp, String subagent) throws IOException {
		TOOL_ARGUMENTS = USER_INPUT_ARGUMENTS;
		Path library = Files.createDirectories(tmp.resolve("lib"));
		Path target = Files.createDirectories(library.resolve("target"));
		Files.writeString(target.resolve("manifest.yml"), "name: target\nversion: 0.1.0\n");
		Files.createDirectories(target.resolve("types"));
		Files.writeString(target.resolve("types/TargetNote.yml"), """
				name: TargetNote
				description: "what the target's work leaves"
				ownProperties:
				  - name: note
				    type: string
				    description: "the finding"
				parents: []
				creationPermitted: true
				""");
		Files.writeString(target.resolve("goal.yml"), """
				stepType: goal
				name: targetDone
				description: "The target's goal is done"
				outputTypeName: TargetNote
				export: true
				""");
		Files.createDirectories(target.resolve("steps"));
		Files.writeString(target.resolve("steps/targetWork.yml"), """
				stepType: action
				name: targetWork
				description: "Does the target's work"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: TargetNote
				prompt: |
				  Target work: {{userInput.content}}
				""");
		Path compose = Files.createDirectories(library.resolve("compose"));
		Files.writeString(compose.resolve("manifest.yml"), "name: compose\nversion: 0.1.0\n");
		Files.createDirectories(compose.resolve("types"));
		Files.writeString(compose.resolve("types/HandoffLog.yml"), """
				name: HandoffLog
				description: "the log of the adventure"
				ownProperties:
				  - name: log
				    type: string
				    description: "what happened"
				parents: []
				creationPermitted: true
				""");
		Files.writeString(compose.resolve("goal.yml"), """
				stepType: goal
				name: composeDone
				description: "The composing goal is done"
				outputTypeName: HandoffLog
				export: true
				""");
		Files.createDirectories(compose.resolve("steps"));
		Files.writeString(compose.resolve("steps/composeWork.yml"), """
				stepType: action
				name: composeWork
				description: "Decides what to do, delegating to the target agent"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: HandoffLog
				subagents:
				  - name: %s
				prompt: |
				  Decide what to do from what the user said.
				  What they said: {{userInput.content}}
				""".formatted(subagent));
		return SpecSource.parse("folder:" + library.toAbsolutePath()).resolve();
	}

	/**
	 * The two-pack source with a declared dynamic consuming type: the composing step
	 * names the target consuming {@code TargetBrief}, and the target's own step takes
	 * that type as its input. Both packs declare the type — the validator's vocabulary is
	 * per pack — so the source's dictionary carries it and the delegating tool can
	 * present its properties.
	 * @param tmp the test's temp directory
	 * @return the resolved source over the two packs
	 */
	private ResolvedSpecSource dynamicConsumingSource(Path tmp) throws IOException {
		TOOL_ARGUMENTS = BRIEF_ARGUMENTS;
		Path library = Files.createDirectories(tmp.resolve("lib"));
		Path target = Files.createDirectories(library.resolve("target"));
		Files.writeString(target.resolve("manifest.yml"), "name: target\nversion: 0.1.0\n");
		Files.createDirectories(target.resolve("types"));
		Files.writeString(target.resolve("types/TargetNote.yml"), """
				name: TargetNote
				description: "what the target's work leaves"
				ownProperties:
				  - name: note
				    type: string
				    description: "the finding"
				parents: []
				creationPermitted: true
				""");
		Files.writeString(target.resolve("types/TargetBrief.yml"), briefType());
		Files.writeString(target.resolve("goal.yml"), """
				stepType: goal
				name: targetDone
				description: "The target's goal is done"
				outputTypeName: TargetNote
				export: true
				""");
		Files.createDirectories(target.resolve("steps"));
		Files.writeString(target.resolve("steps/targetWork.yml"), """
				stepType: action
				name: targetWork
				description: "Does the target's work"
				inputTypeNames:
				  - TargetBrief
				outputTypeName: TargetNote
				prompt: |
				  Target brief: {{targetBrief.topic}} — urgency {{targetBrief.urgency}}
				""");
		Path compose = Files.createDirectories(library.resolve("compose"));
		Files.writeString(compose.resolve("manifest.yml"), "name: compose\nversion: 0.1.0\n");
		Files.createDirectories(compose.resolve("types"));
		Files.writeString(compose.resolve("types/HandoffLog.yml"), """
				name: HandoffLog
				description: "the log of the adventure"
				ownProperties:
				  - name: log
				    type: string
				    description: "what happened"
				parents: []
				creationPermitted: true
				""");
		Files.writeString(compose.resolve("types/TargetBrief.yml"), briefType());
		Files.writeString(compose.resolve("goal.yml"), """
				stepType: goal
				name: composeDone
				description: "The composing goal is done"
				outputTypeName: HandoffLog
				export: true
				""");
		Files.createDirectories(compose.resolve("steps"));
		Files.writeString(compose.resolve("steps/composeWork.yml"), """
				stepType: action
				name: composeWork
				description: "Decides what to do, delegating to the target agent"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: HandoffLog
				subagents:
				  - name: target
				    consuming: TargetBrief
				prompt: |
				  Decide what to do from what the user said.
				  What they said: {{userInput.content}}
				""");
		return SpecSource.parse("folder:" + library.toAbsolutePath()).resolve();
	}

	private static String briefType() {
		return """
				name: TargetBrief
				description: "the brief the composing agent hands the target"
				ownProperties:
				  - name: topic
				    type: string
				    description: "what the brief is about"
				  - name: urgency
				    type: string
				    description: "how urgent the brief is"
				parents: []
				creationPermitted: true
				""";
	}

}
