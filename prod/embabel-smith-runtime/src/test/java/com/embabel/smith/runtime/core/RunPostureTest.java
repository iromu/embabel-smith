/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import com.embabel.agent.api.tool.config.ToolLoopConfiguration;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.Budget;
import com.embabel.agent.spi.loop.AutoCorrectionPolicy;
import com.embabel.smith.runtime.AgentSpecRunService;
import com.embabel.smith.runtime.TestPacks;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The posture a run states about itself before it executes: that it states it at all,
 * that it states it <em>before</em> anything runs, and that each of the five facts in it
 * comes from the one place that actually knows it.
 *
 * <p>
 * <b>Why the ordering is a separate assertion.</b> The point of a posture line is that it
 * arrives while a different choice is still possible, which is also the case a run that
 * hangs or burns its timeouts never reaches — a report assembled afterwards cannot show a
 * run that never finished. So the platform is wrapped in a proxy that, at the moment it
 * is asked to run, reads what has already been written to stderr. That is the assertion
 * the box asks for ("before it executes"), not a paraphrase of it. The same proxy trick
 * 8.3 used for the options a run was handed: what a run gives cannot be read afterwards,
 * and neither can what it had already said.
 *
 * <p>
 * <b>Why the guardrail half contrasts two lists.</b> The classes checking this run are
 * the ones the platform's registry instantiated; the classes this boot was <em>told</em>
 * to install are a property. A posture that printed only the property would report a
 * mistyped name as a guardrail. Both are printed, and the leg that names a class which
 * never instantiated is the leg that proves the line is reading the registry and not its
 * own configuration.
 *
 * <p>
 * Runs with no model and no endpoint: a local server answers 404 so a stray model call
 * fails fast rather than retrying, as in the module's other offline tests. The lines
 * themselves are also produced directly from an ingest, with no run at all, for the legs
 * where ordering is not the claim.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_API_KEY=test", "OPENAI_CUSTOM_MODELS=test-model",
		"embabel.models.default-llm=test-model", "embabel.agent.platform.action-qos.default.max-attempts=1" })
class RunPostureTest {

	private static volatile HttpServer fakeEndpoint;

	private final ByteArrayOutputStream err = new ByteArrayOutputStream();

	private final PrintStream originalErr = System.err;

	@TempDir
	Path tmp;

	@Autowired
	private AgentPlatform platform;

	/**
	 * The platform's own tool-loop settings as this boot made them, which is the object
	 * the ceiling line reports rather than a number this module keeps.
	 */
	@Autowired
	private ToolLoopConfiguration toolLoop;

	@Autowired
	private Environment environment;

	@AfterAll
	static void stopFakeEndpoint() {
		if (fakeEndpoint != null) {
			fakeEndpoint.stop(0);
		}
	}

	@BeforeEach
	void captureStderr() {
		System.setErr(new PrintStream(this.err, true));
	}

	@AfterEach
	void restoreStderr() {
		System.setErr(this.originalErr);
	}

	@DynamicPropertySource
	static void fakeEndpointUrl(DynamicPropertyRegistry registry) {
		registry.add("OPENAI_CUSTOM_BASE_URL", () -> {
			try {
				HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
				server.createContext("/", exchange -> {
					byte[] body = "not found".getBytes();
					exchange.getResponseHeaders().set("Content-Type", "application/json");
					exchange.sendResponseHeaders(HttpURLConnection.HTTP_NOT_FOUND, body.length);
					try (OutputStream os = exchange.getResponseBody()) {
						os.write(body);
					}
				});
				server.start();
				fakeEndpoint = server;
				return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
			}
			catch (IOException ex) {
				throw new IllegalStateException(ex);
			}
		});
	}

	@Test
	void thePostureIsOutBeforeThePlatformIsAskedToRun() throws IOException {
		AtomicBoolean seenAtTheRunCall = new AtomicBoolean();
		Path library = TestPacks.library(tmp, "explain");
		RecordingPlatform recorder = new RecordingPlatform(this.platform,
				() -> seenAtTheRunCall.set(this.err.toString().contains("Posture:")));

		newService(recorder.proxy(), tmp).run("folder:" + library, "explainDone", "anything", null, TrustTier.STANDARD);

		assertThat(recorder.askedToRun)
			.as("the run really reached the platform, so the check below is about a"
					+ " run and not about a call that never happened")
			.isTrue();
		assertThat(seenAtTheRunCall)
			.as("at the moment the platform was asked to run, the posture was already"
					+ " written: a run that hangs or dies on its timeouts has still said what it stood on")
			.isTrue();
	}

	@Test
	void withNothingConfiguredTheLinesStillPrintAndNameTheDefaults() throws IOException {
		Path library = TestPacks.library(tmp, "explain");

		newService(this.platform, tmp).run("folder:" + library, "explainDone", "anything", null, TrustTier.STANDARD);

		String printed = this.err.toString();
		assertThat(printed).contains("Posture: tier STANDARD")
			.contains("[file, search, web]")
			.as("the tier's allowlist is a set inside an enum, so the default run prints it rather than leaving a"
					+ " reader to guess that a plain boot has no shell reach")
			.contains("declare no tool groups")
			.contains("no pack was read from the source and left out")
			.contains("cost 2.00, 50 actions, 1000000 tokens")
			.contains("the platform's own defaults")
			.contains("tool-loop ceiling");
	}

	@Test
	void theTierLineSplitsWhatThePacksDeclareByWhatTheTierAdmits() throws IOException {
		IngestedSource shellPack = ingest(tmp, "shell");

		List<String> standard = RunPosture.lines(shellPack, TrustTier.STANDARD, Budget.DEFAULT, null);
		List<String> high = RunPosture.lines(shellPack, TrustTier.HIGH, Budget.DEFAULT, null);

		assertThat(standard).anyMatch((line) -> line.contains("tier STANDARD") && line.contains("[file, search, web]"));
		assertThat(standard)
			.anyMatch((line) -> line.contains("declare tool groups [shell]") && line.contains("refuses [shell]"))
			.as("the role the pack wants is named as refused rather than silently dropped from the plan");
		assertThat(high).anyMatch((line) -> line.contains("admits [shell]") && line.contains("refuses nothing"))
			.as("the same pack under the other tier is the control: the split is about the tier, not about the"
					+ " reading of the pack")
			.anyMatch((line) -> line.contains("tier HIGH") && line.contains("[*]"));
	}

	@Test
	void aPackTheSourceReadButDidNotDeployIsNamedWithTheGoalItCost() throws IOException {
		// Two packs, because retiring the only one is a source with nothing in it, which
		// the ingest refuses before any posture exists: the exclusion this line is about
		// is a run that still happens.
		Path retired = TestPacks.library(this.tmp.resolve("retired"), "explain", "unreachable");
		Files.writeString(retired.resolve("explain/lifecycle.yml"), "state: \"RETIRED\"\n");

		List<String> lines = RunPosture.lines(ingest(retired), TrustTier.STANDARD, Budget.DEFAULT, null);

		assertThat(lines)
			.anyMatch((line) -> line.contains("read from the source but not deployed") && line.contains("explain")
					&& line.contains("explainDone"))
			.as("named with the goal it would have exported, which is the difference between a goal nobody"
					+ " exported and one a retirement took away");
		assertThat(RunPosture.lines(ingest(TestPacks.library(this.tmp.resolve("control"), "explain")),
				TrustTier.STANDARD, Budget.DEFAULT, null))
			.anyMatch((line) -> line.contains("no pack was read from the source and left out"))
			.as("and the same pack with nothing stamped on it says the ordinary thing, so the clause above is"
					+ " about the retirement and not about the sentence always being there");
	}

	@Test
	void aGuardrailNameThatDidNotInstantiateShowsAsAbsentRatherThanConfigured() throws IOException {
		List<String> lines = RunPosture.lines(emptyIngest("absent"), TrustTier.STANDARD, Budget.DEFAULT,
				RunPosture
					.configuredGuardrails(new MockEnvironment().withProperty(RunPosture.USER_INPUT_GUARDRAIL_PROPERTY,
							"com.embabel.smith.runtime.guardrails.NotInstalledAtAll")));

		assertThat(lines)
			.anyMatch((line) -> line.contains("NotInstalledAtAll") && line.contains("NOT checking this run"))
			.as("the registry's own list is what the line reports as checking the run, so a name that failed to"
					+ " instantiate is visible as absent instead of as a guardrail");
		assertThat(RunPosture.lines(emptyIngest("installed"), TrustTier.STANDARD, Budget.DEFAULT,
				RunPosture.configuredGuardrails(new MockEnvironment()
					.withProperty(RunPosture.USER_INPUT_GUARDRAIL_PROPERTY,
							"com.embabel.smith.runtime.guardrails.PromptInjectionGuardRail")
					.withProperty(RunPosture.GUARDRAIL_FAIL_ON_ERROR_PROPERTY, "true"))))
			.anyMatch((line) -> line.contains("PromptInjectionGuardRail") && !line.contains("NOT checking this run"))
			.as("the class this module actually ships is instantiated by this boot, so the same sentence reads"
					+ " differently for it — and fail-on-error is printed as what it says, not as a guess")
			.anyMatch((line) -> line.contains("fails the boot"));
		assertThat(RunPosture.lines(emptyIngest("nothing"), TrustTier.STANDARD, Budget.DEFAULT,
				RunPosture.configuredGuardrails(new MockEnvironment())))
			.anyMatch((line) -> line.contains("no guardrail class"))
			.as("nothing configured is stated as nothing configured, not left out of the line");
	}

	@Test
	void theBudgetLineSaysWhetherTheseAreDefaultsOrNumbersThisBootStated() throws IOException {
		assertThat(RunPosture.lines(emptyIngest("stated"), TrustTier.STANDARD, new Budget(0.25, 3, 1234), null))
			.anyMatch((line) -> line.contains("cost 0.25, 3 actions, 1234 tokens")
					&& line.contains("stated by this boot"));
		assertThat(RunPosture.lines(emptyIngest("defaults"), TrustTier.STANDARD, Budget.DEFAULT, null))
			.anyMatch((line) -> line.contains("the platform's own defaults, unchanged"))
			.as("the identity the budget handover asserts is visible to a reader here too: an untouched boot says"
					+ " it moved nothing");
	}

	@Test
	void theToolLoopLineStatesBothBoundsAndSaysWhichOneThisHostCanMove() throws IOException {
		assertThat(RunPosture.lines(emptyIngest("bean"), TrustTier.STANDARD, Budget.DEFAULT,
				RunPosture.configured(new MockEnvironment(), this.toolLoop)))
			.anyMatch((line) -> line.contains(String.valueOf(this.toolLoop.getMaxIterations()))
					&& line.contains(String.valueOf(this.toolLoop.getToolNotFound().getMaxRetries()))
					&& line.contains(RunPosture.TOOL_NOT_FOUND_RETRIES_PROPERTY) && line.contains("no reader")
					&& line.contains("the platform's own default, unchanged") && line.contains("arrives as its effect"))
			.as("both numbers are the boot's bean's own, each named by the property it is written in, and the"
					+ " line keeps them apart: the retry count reaches the loop, the bean's iteration field is"
					+ " read by nothing on 1.5.4, so only the first is a knob this deployment has");

		assertThat(RunPosture.lines(emptyIngest("moved"), TrustTier.STANDARD, Budget.DEFAULT,
				new RunPosture.Configured(List.of(), List.of(), false, new RunPosture.ToolLoop(7, 1))))
			.anyMatch((line) -> line.contains("stops at 7") && line.contains("gets 1 correction")
					&& line.contains("a number this boot moved"))
			.as("the control that keeps the sentence above from being a restatement of the defaults: numbers"
					+ " that are not the platform's own print as numbers that are not the platform's own, which"
					+ " is what proves the line reads an object rather than reciting a constant");

		assertThat(RunPosture.lines(emptyIngest("none"), TrustTier.STANDARD, Budget.DEFAULT, null))
			.anyMatch((line) -> line.contains("tool-loop ceiling") && line.contains("not named here")
					&& line.contains(RunPosture.TOOL_LOOP_CEILING_PROPERTY) && line.contains("arrives as its effect"))
			.as("a host that never handed the bean over — the studio, an A2A embed — says that rather than"
					+ " printing a number it did not read, and still says what a ceiling stop looks like");
	}

	@Test
	void theToolLoopNumbersThisRuntimeWritesDownAreThePlatformSOwn() {
		RunPosture.ToolLoop unbound = RunPosture.toolLoop(new ToolLoopConfiguration());

		assertThat(unbound.toolNotFoundRetries())
			.as("the platform's own class, built with no properties in sight, is what this runtime's"
					+ " application.yml has to agree with for the boot to have changed nothing")
			.isEqualTo(AutoCorrectionPolicy.DEFAULT_MAX_RETRIES)
			.isEqualTo(this.environment.getProperty(RunPosture.TOOL_NOT_FOUND_RETRIES_PROPERTY, int.class, -1));
		assertThat(unbound.maxIterations())
			.as("and the same for the ceiling, whose written-down number is the number the platform's class"
					+ " defaults to even though its loop does not read it")
			.isEqualTo(this.environment.getProperty(RunPosture.TOOL_LOOP_CEILING_PROPERTY, int.class, -1));
	}

	private AgentSpecRunService newService(AgentPlatform platform, Path traceDir) {
		return new AgentSpecRunService(platform, traceDir.resolve("runs.jsonl"), null, null, null);
	}

	/**
	 * An ingest with no run, for the legs where the claim is about the lines and not
	 * about their timing.
	 */
	private IngestedSource ingest(Path libraryDir, String... packs) throws IOException {
		Path library = (packs.length == 0) ? libraryDir : TestPacks.library(libraryDir, packs);
		return new RuntimeCore(this.platform).ingest(TestPacks.resolve(library));
	}

	private IngestedSource emptyIngest(String under) throws IOException {
		return ingest(TestPacks.library(this.tmp.resolve(under), "unreachable"));
	}

	/**
	 * Forwards everything to the real platform, calling back at the instant it is asked
	 * to run.
	 */
	private static final class RecordingPlatform {

		private final AgentPlatform delegate;

		private final Runnable atRunCall;

		private volatile boolean askedToRun;

		private RecordingPlatform(AgentPlatform delegate, Runnable atRunCall) {
			this.delegate = delegate;
			this.atRunCall = atRunCall;
		}

		private AgentPlatform proxy() {
			return (AgentPlatform) Proxy.newProxyInstance(AgentPlatform.class.getClassLoader(),
					new Class<?>[] { AgentPlatform.class }, (proxy, method, args) -> forward(method, args));
		}

		private Object forward(Method method, Object[] args) throws Throwable {
			if ("runAgentFrom".equals(method.getName())) {
				this.askedToRun = true;
				this.atRunCall.run();
			}
			try {
				return (args == null) ? method.invoke(this.delegate) : method.invoke(this.delegate, args);
			}
			catch (InvocationTargetException ex) {
				throw ex.getCause();
			}
		}

	}

}
