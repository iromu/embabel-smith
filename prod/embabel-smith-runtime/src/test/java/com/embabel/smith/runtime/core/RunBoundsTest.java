/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.file.Path;

import com.embabel.agent.api.common.PlannerType;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.Budget;
import com.embabel.agent.core.ProcessOptions;
import com.embabel.smith.runtime.TestPacks;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The bounds a run is given, checked at the two places that can be checked: what the boot
 * makes of the properties, and what the platform is actually asked to enforce.
 *
 * <p>
 * <b>Why the second place is a captured argument.</b> A run's bounds are not visible
 * afterwards — {@code AgentProcessStatusCode} has no cost, token or action value, so a
 * process cannot be asked "did a bound stop you". Asking the platform what it was handed
 * is the only assertion that survives the platform's own defaults changing, and it is the
 * assertion that matters: a {@link Budget} built here and never handed over enforces
 * nothing. So the platform is wrapped in a proxy that records the {@link ProcessOptions}
 * argument and otherwise forwards, and the test reads the budget off the recorded call.
 *
 * <p>
 * <b>Why the bound-naming sentence is tested twice over.</b> The comparison lives in
 * {@link RunBounds}, and it is tested against numbers directly: a run that meets one
 * limit names that one bound and not the other two, and a run under all three names
 * nothing, which is the control that stops "names a bound" from being a sentence the
 * runtime always prints. The same sentence is then produced by an actual run of a pack
 * whose goal cannot be reached, under an action budget of zero, so the sentence is shown
 * to travel from a real process through the failure path a reader would see it in. The
 * zero is not a stunt: a run allowed no actions is the case where the bound is the whole
 * of the explanation.
 *
 * <p>
 * Runs with no model and no endpoint: a local server answers 404 so a stray model call
 * fails fast rather than retrying, as in the module's other offline tests.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_API_KEY=test", "OPENAI_CUSTOM_MODELS=test-model",
		"embabel.models.default-llm=test-model", "embabel.agent.platform.action-qos.default.max-attempts=1" })
class RunBoundsTest {

	private static volatile HttpServer fakeEndpoint;

	@AfterAll
	static void stopFakeEndpoint() {
		if (fakeEndpoint != null) {
			fakeEndpoint.stop(0);
		}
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

	@Autowired
	private AgentPlatform platform;

	@Test
	void nothingWrittenDownHandsThePlatformThePlatformOwns() {
		assertThat(RunBounds.budget(new MockEnvironment())).as("an untouched boot returns the platform's object"
				+ " itself, not a copy whose three numbers happen to agree, so the default run provably did not move")
			.isSameAs(Budget.DEFAULT);
	}

	@Test
	void eachBoundIsItsOwnKnobAndLeavesTheOtherTwoWhereTheyWere() {
		Budget actions = RunBounds.budget(new MockEnvironment().withProperty(RunBounds.ACTIONS_PROPERTY, "3"));
		assertThat(actions).isNotSameAs(Budget.DEFAULT);
		assertThat(actions.getActions()).isEqualTo(3);
		assertThat(actions.getCost()).isEqualTo(Budget.DEFAULT_COST_LIMIT);
		assertThat(actions.getTokens()).isEqualTo(Budget.DEFAULT_TOKEN_LIMIT);

		Budget cost = RunBounds.budget(new MockEnvironment().withProperty(RunBounds.COST_PROPERTY, "0.25"));
		assertThat(cost.getCost()).isEqualTo(0.25);
		assertThat(cost.getActions()).isEqualTo(Budget.DEFAULT_ACTION_LIMIT);
		assertThat(cost.getTokens()).isEqualTo(Budget.DEFAULT_TOKEN_LIMIT);

		Budget tokens = RunBounds.budget(new MockEnvironment().withProperty(RunBounds.TOKENS_PROPERTY, "500"));
		assertThat(tokens.getTokens()).isEqualTo(500);
		assertThat(tokens.getCost()).isEqualTo(Budget.DEFAULT_COST_LIMIT);
		assertThat(tokens.getActions()).isEqualTo(Budget.DEFAULT_ACTION_LIMIT);
	}

	@Test
	void theBudgetIsHandedToThePlatformInTheSameCallThatNamesThePlanner(@TempDir Path tmp) throws Exception {
		Budget asked = new Budget(0.25, 3, 1234);
		RecordingPlatform recorder = new RecordingPlatform(this.platform);
		RuntimeCore core = new RuntimeCore(recorder.proxy(), null, asked);

		core.run(core.ingest(TestPacks.resolve(TestPacks.library(tmp, "unreachable"))), "ghostDone", "any input", null,
				TrustTier.STANDARD);

		assertThat(recorder.options).as("the run's call into the platform carries the bounds").isNotNull();
		assertThat(recorder.options.getBudget()).isEqualTo(asked);
		assertThat(recorder.options.getPlannerType()).as("and the planner, which is the other thing that call decides")
			.isEqualTo(PlannerType.GOAP);
	}

	@Test
	void aMovedKnobAlsoHandsOverThePolicyThatMakesItBind(@TempDir Path tmp) throws Exception {
		Budget asked = new Budget(0.25, 3, 1234);
		RecordingPlatform recorder = new RecordingPlatform(this.platform);
		RuntimeCore core = new RuntimeCore(recorder.proxy(), null, asked);

		core.run(core.ingest(TestPacks.resolve(TestPacks.library(tmp, "unreachable"))), "ghostDone", "any input", null,
				TrustTier.STANDARD);

		// The budget's three numbers are bookkeeping on their own — measured over a real
		// endpoint, a cross-pack run completes unchanged under an action allowance of one
		// and a cost ceiling of zero, because the platform's default policy stops a
		// process only when it is stuck. Enforcement lives in the policy, so a run
		// configured with bounds has to arrive with a policy that is not the one every
		// run already had.
		assertThat(recorder.options.getProcessControl().getEarlyTerminationPolicy())
			.as("the policy that turns the numbers into a stop travels with them")
			.isNotSameAs(ProcessOptions.DEFAULT.getProcessControl().getEarlyTerminationPolicy());
	}

	@Test
	void anUntouchedBudgetAsksForNoEnforcementOfItsOwn() {
		// The default budget carries the platform's own numbers, and handing those back
		// as bounds would start stopping runs that were never promised a ceiling.
		// Silence here is the same claim the boot-level leg makes about ProcessOptions
		// itself.
		assertThat(RunBounds.terminationPolicy(Budget.DEFAULT)).isNull();
		assertThat(RunBounds.terminationPolicy(new Budget(1.0, 3, 500))).isNotNull();
	}

	@Test
	void anUntouchedBootAsksThePlatformForExactlyWhatItWouldHaveDoneAnyway(@TempDir Path tmp) throws Exception {
		RecordingPlatform recorder = new RecordingPlatform(this.platform);
		RuntimeCore core = new RuntimeCore(recorder.proxy());

		core.run(core.ingest(TestPacks.resolve(TestPacks.library(tmp, "unreachable"))), "ghostDone", "any input", null,
				TrustTier.STANDARD);

		assertThat(recorder.options).isEqualTo(ProcessOptions.DEFAULT.withPlannerType(PlannerType.GOAP));
	}

	@Test
	void aRunThatUsedUpItsActionsSaysSoRatherThanEndingAsAFailedStep(@TempDir Path tmp) throws Exception {
		RunOutcome outcome = runUnreachable(tmp, new Budget(Budget.DEFAULT_COST_LIMIT, 0, Budget.DEFAULT_TOKEN_LIMIT));

		assertThat(outcome.success()).isFalse();
		assertThat(outcome.error()).contains("action bound")
			.contains("limit of 0")
			.as("the bound is named with both numbers, so a reader can tell a zero nobody meant from a zero"
					+ " the run really spent");
	}

	@Test
	void aRunWellUnderItsBoundsNamesNoBound(@TempDir Path tmp) throws Exception {
		RunOutcome outcome = runUnreachable(tmp, Budget.DEFAULT);

		assertThat(outcome.success()).isFalse();
		assertThat(outcome.error()).doesNotContain("bound")
			.as("the same unreachable goal, under the default bounds, is still the unmet-precondition failure it"
					+ " always was: the bound sentence is not a footer the runtime always prints")
			.contains("not achieved");
	}

	@Test
	void theComparisonNamesTheLimitItMetAndOnlyThatOne() {
		Budget bounds = new Budget(2.0, 50, 1000);

		assertThat(RunBounds.boundReached(bounds, 0.1, 20, 50)).contains("action bound")
			.doesNotContain("token bound")
			.doesNotContain("cost bound");
		assertThat(RunBounds.boundReached(bounds, 0.1, 1000, 4)).contains("token bound")
			.doesNotContain("action bound")
			.doesNotContain("cost bound");
		assertThat(RunBounds.boundReached(bounds, 2.0, 20, 4)).contains("cost bound")
			.doesNotContain("action bound")
			.doesNotContain("token bound");
		assertThat(RunBounds.boundReached(bounds, 1.5, 900, 49))
			.as("under all three is silence, not a shorter" + " sentence")
			.isEmpty();
		assertThat(RunBounds.boundReached(bounds, 2.0, 1000, 50)).contains("action bound")
			.contains("token bound")
			.contains("cost bound")
			.as("and a run that hit all three at once is not allowed to be reported as one of them");
	}

	/**
	 * The pack whose goal cannot be reached, run once, so both bound legs share the
	 * fixture.
	 */
	private RunOutcome runUnreachable(Path tmp, Budget budget) throws Exception {
		RuntimeCore core = new RuntimeCore(this.platform, null, budget);
		IngestedSource ingested = core.ingest(TestPacks.resolve(TestPacks.library(tmp, "unreachable")));
		return core.run(ingested, "ghostDone", "any input", null, TrustTier.STANDARD);
	}

	/**
	 * Forwards everything to the real platform, remembering the options of the run it was
	 * asked for.
	 */
	private static final class RecordingPlatform {

		private final AgentPlatform delegate;

		private ProcessOptions options;

		private RecordingPlatform(AgentPlatform delegate) {
			this.delegate = delegate;
		}

		private AgentPlatform proxy() {
			return (AgentPlatform) Proxy.newProxyInstance(AgentPlatform.class.getClassLoader(),
					new Class<?>[] { AgentPlatform.class }, (proxy, method, args) -> forward(method, args));
		}

		private Object forward(Method method, Object[] args) throws Throwable {
			if ("runAgentFrom".equals(method.getName()) && args != null && args.length > 1
					&& args[1] instanceof ProcessOptions processOptions) {
				this.options = processOptions;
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
