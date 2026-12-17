/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.graalpyspike;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.EnvironmentAccess;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.ResourceLimits;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.io.FileSystem;
import org.graalvm.polyglot.io.IOAccess;
import org.graalvm.python.embedding.GraalPyResources;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The four pre-registered probes of the GraalPy spike, each one a real script executed
 * through the engine shape it measures, so a pass is an execution, not a claim.
 *
 * @author Ivan Rodriguez
 */
class GraalPyProbeTest {

	static final String LANG = "python";

	/**
	 * The engine's pre-registered wall-clock budget the cold-cost probe is measured
	 * against.
	 */
	static final long WATCHDOG_BUDGET_MILLIS = 5_000L;

	private static final Map<String, EmbedAttempt> ATTEMPTS = new ConcurrentHashMap<>();

	private static final Map<String, ProbeHarness.Outcome<?>> OUTCOMES = new ConcurrentHashMap<>();

	// scripts

	static final String TRIVIAL_SCRIPT = """
			import sys
			print("hello from graalpy")
			print("argv-length:", len(sys.argv))
			""";

	static final String COLD_SCRIPT = """
			import hashlib
			import pathlib
			print(hashlib.sha256(b"smith").hexdigest()[:12])
			""";

	static final String INFINITE_LOOP = """
			x = 0
			while True:
			    x = x + 1
			""";

	// probe 1: embed

	record EmbedAttempt(String name, boolean worked, long millis, String stdout, String stderr, String failure) {
	}

	record EmbedProbe(List<EmbedAttempt> attempts) {

		boolean anyWorked() {
			return attempts.stream().anyMatch(EmbedAttempt::worked);
		}

		EmbedAttempt hardenedBare() {
			return attempts.get(0);
		}
	}

	static EmbedProbe runEmbedProbe() {
		System.out.println("[poc29] JVM under test: " + System.getProperty("java.vm.name") + " "
				+ System.getProperty("java.version") + " (" + System.getProperty("java.vm.vendor") + ")");
		List<EmbedAttempt> attempts = List.of(attempt("A-hardened-bare-builder", GraalPyProbeTest::hardenedBareAttempt),
				attempt("B-resources-builder-hardened", GraalPyProbeTest::resourcesBuilderAttempt),
				attempt("C-resources-no-hardening", GraalPyProbeTest::resourcesPlainAttempt));
		for (EmbedAttempt entry : attempts) {
			System.out.println("[poc29] probe1 " + entry.name() + " => " + (entry.worked() ? "WORKED" : "FAILED")
					+ " in " + entry.millis() + "ms");
			if (entry.worked()) {
				System.out.println("[poc29] probe1 stdout: " + entry.stdout().replace("\n", " | ").trim());
			}
			else {
				System.out.println("[poc29] probe1 failure: " + entry.failure());
			}
		}
		return new EmbedProbe(attempts);
	}

	static EmbedAttempt attempt(String name, Supplier<EmbedAttempt> factory) {
		return ATTEMPTS.computeIfAbsent(name, (key) -> factory.get());
	}

	static EmbedAttempt runAttempt(String name, ThrowingBody body) {
		long started = System.nanoTime();
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ByteArrayOutputStream err = new ByteArrayOutputStream();
			body.run(out, err);
			return new EmbedAttempt(name, true, (System.nanoTime() - started) / 1_000_000L,
					out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8), null);
		}
		catch (Throwable t) {
			return new EmbedAttempt(name, false, (System.nanoTime() - started) / 1_000_000L, "", "",
					ProbeHarness.describe(t));
		}
	}

	interface ThrowingBody {

		void run(ByteArrayOutputStream out, ByteArrayOutputStream err) throws Exception;

	}

	static EmbedAttempt hardenedBareAttempt() {
		return runAttempt("A-hardened-bare-builder", (out, err) -> {
			Context context = hardenedBuilder(Context.newBuilder(LANG), out, err).build();
			try {
				context.eval(source(TRIVIAL_SCRIPT));
			}
			finally {
				closeQuietly(context);
			}
		});
	}

	static EmbedAttempt resourcesBuilderAttempt() {
		return runAttempt("B-resources-builder-hardened", (out, err) -> {
			Context context = hardenedBuilder(GraalPyResources.contextBuilder(), out, err).build();
			try {
				context.eval(source(TRIVIAL_SCRIPT));
			}
			finally {
				closeQuietly(context);
			}
		});
	}

	static EmbedAttempt resourcesPlainAttempt() {
		return runAttempt("C-resources-no-hardening", (out, err) -> {
			Context context = GraalPyResources.contextBuilder().out(out).err(err).build();
			try {
				context.eval(source(TRIVIAL_SCRIPT));
			}
			finally {
				closeQuietly(context);
			}
		});
	}

	// probe 2: cold cost

	record ColdRun(int iteration, long contextBuildMillis, long firstEvalMillis, long totalMillis) {
	}

	record ColdCost(List<ColdRun> runs, long warmRerunMillis, long medianColdTotalMillis, String entryPoint) {
	}

	static ColdCost runColdCostProbe() {
		EmbedAttempt entry = bestWorking();
		List<ColdRun> runs = new ArrayList<>();
		for (int iteration = 1; iteration <= 5; iteration++) {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ByteArrayOutputStream err = new ByteArrayOutputStream();
			long buildStarted = System.nanoTime();
			Context context = openProbeContext(out, err).build();
			long buildMillis = (System.nanoTime() - buildStarted) / 1_000_000L;
			long evalStarted = System.nanoTime();
			context.eval(source(COLD_SCRIPT));
			long evalMillis = (System.nanoTime() - evalStarted) / 1_000_000L;
			closeQuietly(context);
			runs.add(new ColdRun(iteration, buildMillis, evalMillis, buildMillis + evalMillis));
			System.out.println("[poc29] probe2 iteration " + iteration + ": build " + buildMillis + "ms, first eval "
					+ evalMillis + "ms, total " + (buildMillis + evalMillis) + "ms");
		}
		long warmRerun = warmRerunMillis();
		long median = runs.stream().map(ColdRun::totalMillis).sorted().toList().get(runs.size() / 2);
		System.out.println("[poc29] probe2 median cold total: " + median + "ms (budget " + WATCHDOG_BUDGET_MILLIS
				+ "ms), warm re-run on a live context: " + warmRerun + "ms");
		return new ColdCost(runs, warmRerun, median, entry.name());
	}

	static long warmRerunMillis() {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ByteArrayOutputStream err = new ByteArrayOutputStream();
		Context context = openProbeContext(out, err).build();
		try {
			context.eval(source(COLD_SCRIPT));
			long started = System.nanoTime();
			context.eval(source(COLD_SCRIPT));
			return (System.nanoTime() - started) / 1_000_000L;
		}
		finally {
			closeQuietly(context);
		}
	}

	// probe 3: limits

	record LimitProbe(boolean statementLimitTripped, boolean classifiedAsResourceExhausted, boolean alsoCancelled,
			long tripMillis, boolean watchdogEndedTheRun, long watchdogReturnMillis, String watchdogOutcome) {
	}

	static LimitProbe runLimitProbe() {
		boolean statementLimitTripped = false;
		boolean classifiedAsResourceExhausted = false;
		boolean alsoCancelled = false;
		long tripMillis = -1L;
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ByteArrayOutputStream err = new ByteArrayOutputStream();
			Context context = hardenedBuilder(Context.newBuilder(LANG), out, err)
				.resourceLimits(ResourceLimits.newBuilder().statementLimit(100_000L, null).build())
				.build();
			long started = System.nanoTime();
			try {
				context.eval(source(INFINITE_LOOP));
			}
			catch (PolyglotException ex) {
				statementLimitTripped = true;
				classifiedAsResourceExhausted = ex.isResourceExhausted();
				alsoCancelled = ex.isCancelled();
				tripMillis = (System.nanoTime() - started) / 1_000_000L;
				System.out.println("[poc29] probe3 statement limit: tripped after " + tripMillis
						+ "ms, isResourceExhausted=" + classifiedAsResourceExhausted + ", isCancelled=" + alsoCancelled
						+ " (the engine must test "
						+ "resource-exhaustion before cancellation, or the limit is mislabelled as a timeout)");
			}
			finally {
				closeQuietly(context);
			}
		}
		catch (Throwable t) {
			System.out.println("[poc29] probe3 statement-limit arm threw: " + ProbeHarness.describe(t));
		}

		boolean watchdogEndedTheRun = false;
		long watchdogReturnMillis = -1L;
		String watchdogOutcome = "no exception";
		AtomicBoolean timedOut = new AtomicBoolean();
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ByteArrayOutputStream err = new ByteArrayOutputStream();
			Context context = hardenedBuilder(Context.newBuilder(LANG), out, err).build();
			Thread watchdog = new Thread(() -> {
				try {
					Thread.sleep(800L);
				}
				catch (InterruptedException ignored) {
					Thread.currentThread().interrupt();
					return;
				}
				timedOut.set(true);
				try {
					context.close(true);
				}
				catch (RuntimeException ignored) {
					// cancelling an already-finished context is expected
				}
			}, "poc29-watchdog");
			watchdog.setDaemon(true);
			watchdog.start();
			long started = System.nanoTime();
			try {
				context.eval(source(INFINITE_LOOP));
			}
			catch (PolyglotException ex) {
				watchdogEndedTheRun = true;
				watchdogOutcome = "cancelled=" + ex.isCancelled() + ", resourceExhausted=" + ex.isResourceExhausted();
				watchdogReturnMillis = (System.nanoTime() - started) / 1_000_000L;
			}
			finally {
				watchdog.interrupt();
				closeQuietly(context);
			}
			if (!watchdogEndedTheRun) {
				watchdogOutcome = "the unbounded loop finished without cancellation — impossible, recorded as-is";
				watchdogReturnMillis = (System.nanoTime() - started) / 1_000_000L;
			}
		}
		catch (Throwable t) {
			System.out.println("[poc29] probe3 watchdog arm threw: " + ProbeHarness.describe(t));
		}
		System.out.println("[poc29] probe3 watchdog: ended the run=" + watchdogEndedTheRun + " after "
				+ watchdogReturnMillis + "ms (" + watchdogOutcome + ")");
		return new LimitProbe(statementLimitTripped, classifiedAsResourceExhausted, alsoCancelled, tripMillis,
				watchdogEndedTheRun, watchdogReturnMillis, watchdogOutcome);
	}

	// probe 4: guest contract

	record GuestContractProbe(String hardenedStdout, boolean leaksHostEnvironment, boolean guestIoAllowedUnderHardening,
			String inputDirInjectable, String emulationStdout, boolean stagedFileRead, String classification) {
	}

	static final String ENV_INTROSPECTION_SCRIPT = """
			import os

			def show(label, fn):
			    try:
			        print(label + ": " + str(fn()))
			    except BaseException as e:
			        print(label + ": raised " + type(e).__name__ + " " + str(e))

			show("environ-type", lambda: type(os.environ).__name__)
			show("environ-len", lambda: len(os.environ))
			show("env-keys", lambda: sorted(os.environ.keys()))
			show("path-in-env", lambda: "PATH" in os.environ)
			show("home-in-env", lambda: "HOME" in os.environ)
			show("input-dir-in-env", lambda: "INPUT_DIR" in os.environ)
			show("input-dir-get", lambda: repr(os.environ.get("INPUT_DIR")))
			show("input-dir-write", lambda: os.environ.__setitem__("INPUT_DIR", "/virtual/staged")
			     or repr(os.environ.get("INPUT_DIR")))

			def io_write():
			    with open("/tmp/poc29-io-probe", "w") as f:
			        f.write("x")
			    return "allowed"

			show("io-write", io_write)
			""";

	static final String INPUT_DIR_PATTERN_SCRIPT = """
			import os
			from pathlib import Path

			folder = os.environ.get("INPUT_DIR", "")
			print("input-dir: " + repr(folder))
			try:
			    root = Path(folder)
			    if folder and root.is_dir():
			        names = sorted((p.name for p in root.iterdir() if p.is_file()))
			        print("staged: " + str(names))
			        print("read: " + (root / "staged.txt").read_text())
			    else:
			        print("staged: unavailable")
			except BaseException as e:
			    print("staged: raised " + type(e).__name__ + " " + str(e))
			""";

	static GuestContractProbe runGuestContractProbe() throws IOException {
		EmbedAttempt hardened = attempt("A-hardened-bare-builder", GraalPyProbeTest::hardenedBareAttempt);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ByteArrayOutputStream err = new ByteArrayOutputStream();
		String hardenedStdout = "";
		if (hardened.worked()) {
			Context context = hardenedBuilder(Context.newBuilder(LANG), out, err).build();
			try {
				context.eval(source(ENV_INTROSPECTION_SCRIPT));
			}
			finally {
				closeQuietly(context);
			}
			hardenedStdout = out.toString(StandardCharsets.UTF_8);
		}
		System.out.println("[poc29] probe4 hardened-set stdout:");
		hardenedStdout.lines().forEach((line) -> System.out.println("[poc29]   " + line));
		boolean leaksHostEnvironment = hardenedStdout.contains("path-in-env: True")
				|| hardenedStdout.contains("home-in-env: True");
		boolean guestIoAllowedUnderHardening = hardenedStdout.contains("io-write: allowed");
		boolean inputDirInjectable = hardenedStdout.lines()
			.anyMatch((line) -> line.startsWith("input-dir-write: '") && !line.contains("raised"));

		String emulationStdout;
		boolean stagedFileRead = false;
		Path stagedDir = Files.createTempDirectory("poc29-staged");
		try {
			Files.writeString(stagedDir.resolve("staged.txt"), "staged-by-the-engine");
			ByteArrayOutputStream emuOut = new ByteArrayOutputStream();
			ByteArrayOutputStream emuErr = new ByteArrayOutputStream();
			// allowHostFileAccess and fileSystem are mutually exclusive on the builder.
			// A bare custom FileSystem starves GraalPy's internal resource loading (the
			// stdlib fails to import), so the scoped FS must be wrapped with
			// FileSystem.allowInternalResourceAccess
			Context context = hardenedBuilder(Context.newBuilder(LANG), emuOut, emuErr,
					IOAccess.newBuilder()
						.fileSystem(FileSystem.allowInternalResourceAccess(new StagedDirFileSystem(stagedDir)))
						.build())
				.build();
			try {
				try {
					context.eval(LANG, "import os\nos.environ['INPUT_DIR'] = '" + stagedDir + "'\n");
					System.out.println("[poc29] probe4 INPUT_DIR injection: ok");
				}
				catch (PolyglotException ex) {
					System.out.println("[poc29] probe4 INPUT_DIR injection: raised " + ProbeHarness.describe(ex));
				}
				context.eval(source(INPUT_DIR_PATTERN_SCRIPT));
			}
			finally {
				closeQuietly(context);
			}
			emulationStdout = emuOut.toString(StandardCharsets.UTF_8);
			stagedFileRead = emulationStdout.contains("read: staged-by-the-engine");
		}
		finally {
			deleteTree(stagedDir);
		}
		System.out.println("[poc29] probe4 emulation stdout:");
		emulationStdout.lines().forEach((line) -> System.out.println("[poc29]   " + line));

		String classification;
		if (stagedFileRead) {
			classification = "EMULATE — the engine can set INPUT_DIR and scope IO to the staged directory;"
					+ " the catalog scripts can run unmodified";
		}
		else if (inputDirInjectable) {
			classification = "PARTIAL — INPUT_DIR is injectable but guest file access is blocked;"
					+ " the scripts would need the bridge surface for reads";
		}
		else {
			classification = "REWRITE — os.environ is not writable in-JVM; the catalog scripts must move"
					+ " to the bridge surface";
		}
		System.out.println("[poc29] probe4 classification: " + classification);
		System.out.println("[poc29] probe4 facts: leaksHostEnvironment=" + leaksHostEnvironment
				+ ", guestIoAllowedUnderHardening=" + guestIoAllowedUnderHardening + ", inputDirInjectable="
				+ inputDirInjectable + ", stagedFileRead=" + stagedFileRead);
		return new GuestContractProbe(hardenedStdout, leaksHostEnvironment, guestIoAllowedUnderHardening,
				String.valueOf(inputDirInjectable), emulationStdout, stagedFileRead, classification);
	}

	// shared plumbing

	static EmbedAttempt bestWorking() {
		EmbedAttempt hardened = attempt("A-hardened-bare-builder", GraalPyProbeTest::hardenedBareAttempt);
		if (hardened.worked()) {
			return hardened;
		}
		EmbedAttempt configured = attempt("B-resources-builder-hardened", GraalPyProbeTest::resourcesBuilderAttempt);
		if (configured.worked()) {
			return configured;
		}
		return attempt("C-resources-no-hardening", GraalPyProbeTest::resourcesPlainAttempt);
	}

	static Context.Builder openProbeContext(ByteArrayOutputStream out, ByteArrayOutputStream err) {
		String entry = bestWorking().name();
		if (entry.startsWith("A")) {
			return hardenedBuilder(Context.newBuilder(LANG), out, err);
		}
		if (entry.startsWith("B")) {
			return hardenedBuilder(GraalPyResources.contextBuilder(), out, err);
		}
		return GraalPyResources.contextBuilder().out(out).err(err);
	}

	static Context.Builder hardenedBuilder(Context.Builder builder, ByteArrayOutputStream out,
			ByteArrayOutputStream err) {
		return hardenedBuilder(builder, out, err, IOAccess.NONE);
	}

	static Context.Builder hardenedBuilder(Context.Builder builder, ByteArrayOutputStream out,
			ByteArrayOutputStream err, IOAccess io) {
		return builder.allowHostAccess(HostAccess.EXPLICIT)
			.allowHostClassLookup((name) -> false)
			.allowCreateThread(false)
			.allowNativeAccess(false)
			.allowCreateProcess(false)
			.allowEnvironmentAccess(EnvironmentAccess.NONE)
			.allowIO(io)
			.out(out)
			.err(err);
	}

	static Source source(String code) {
		try {
			return Source.newBuilder(LANG, code, "poc29-probe.py").build();
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	static void closeQuietly(Context context) {
		try {
			context.close(false);
		}
		catch (RuntimeException ignored) {
			// a cancelled context throws on close; the outcome is already decided
		}
	}

	static void deleteTree(Path root) {
		try (var paths = Files.walk(root)) {
			paths.sorted(Comparator.reverseOrder()).forEach((path) -> {
				try {
					Files.delete(path);
				}
				catch (IOException ignored) {
					// best effort for a temp directory
				}
			});
		}
		catch (IOException ignored) {
			// best effort for a temp directory
		}
	}

	static <T> ProbeHarness.Outcome<T> cachedOutcome(String probe, long outerTimeoutMillis, Supplier<T> body) {
		@SuppressWarnings("unchecked")
		ProbeHarness.Outcome<T> outcome = (ProbeHarness.Outcome<T>) OUTCOMES.computeIfAbsent(probe,
				(key) -> ProbeHarness.run(probe, outerTimeoutMillis, body::get));
		return outcome;
	}

	// the probes

	@Nested
	class Probe1EmbedAndEvaluate {

		@Test
		void someEntryPointEmbedsAndEvaluatesAPythonScriptOnThisJvm() {
			ProbeHarness.Outcome<EmbedProbe> outcome = cachedOutcome("probe1", 180_000L,
					GraalPyProbeTest::runEmbedProbe);
			assertThat(outcome.completed()).as("probe1 must complete, got: " + outcome.failure()).isTrue();
			assertThat(outcome.result().anyWorked()).as("no GraalPy entry point evaluated a script on this JVM")
				.isTrue();
		}

	}

	@Nested
	class Probe2ColdCost {

		@Test
		void theColdContextPlusStdlibImportFitsInsideTheWatchdogBudget() {
			ProbeHarness.Outcome<ColdCost> outcome = cachedOutcome("probe2", 300_000L,
					GraalPyProbeTest::runColdCostProbe);
			assertThat(outcome.completed()).as("probe2 must complete, got: " + outcome.failure()).isTrue();
			assertThat(outcome.result().medianColdTotalMillis())
				.as("median cold total against the pre-registered %d ms budget", WATCHDOG_BUDGET_MILLIS)
				.isLessThanOrEqualTo(WATCHDOG_BUDGET_MILLIS);
		}

	}

	@Nested
	class Probe3Limits {

		@Test
		void theStatementLimitTripsAndIsClassifiedAsResourceExhaustion() {
			ProbeHarness.Outcome<LimitProbe> outcome = cachedOutcome("probe3", 120_000L,
					GraalPyProbeTest::runLimitProbe);
			assertThat(outcome.completed()).as("probe3 must complete, got: " + outcome.failure()).isTrue();
			assertThat(outcome.result().statementLimitTripped()).as("the statement limit never tripped").isTrue();
			assertThat(outcome.result().classifiedAsResourceExhausted())
				.as("the limit trip was not classified as resource exhaustion")
				.isTrue();
		}

		@Test
		void theWatchdogCancelsAHungScriptAndTheRunReturns() {
			ProbeHarness.Outcome<LimitProbe> outcome = cachedOutcome("probe3", 120_000L,
					GraalPyProbeTest::runLimitProbe);
			assertThat(outcome.completed()).as("probe3 must complete, got: " + outcome.failure()).isTrue();
			assertThat(outcome.result().watchdogEndedTheRun()).as("the watchdog did not end the hung run").isTrue();
			assertThat(outcome.result().watchdogReturnMillis()).as("the cancelled run took too long to return")
				.isLessThanOrEqualTo(5_000L);
		}

	}

	@Nested
	class Probe4GuestContract {

		@Test
		void theHardenedSetNeitherLeaksTheHostEnvironmentNorGrantsGuestFileIo() {
			ProbeHarness.Outcome<GuestContractProbe> outcome = cachedOutcome("probe4", 120_000L,
					GraalPyProbeTest::runGuestContractProbeUnchecked);
			assertThat(outcome.completed()).as("probe4 must complete, got: " + outcome.failure()).isTrue();
			assertThat(outcome.result().leaksHostEnvironment()).as("the hardened set leaked the host environment")
				.isFalse();
			assertThat(outcome.result().guestIoAllowedUnderHardening()).as("the hardened set granted guest file IO")
				.isFalse();
		}

		@Test
		void theInputDirPatternIsClassifiedForTheFollowUpsScope() {
			ProbeHarness.Outcome<GuestContractProbe> outcome = cachedOutcome("probe4", 120_000L,
					GraalPyProbeTest::runGuestContractProbeUnchecked);
			assertThat(outcome.completed()).as("probe4 must complete, got: " + outcome.failure()).isTrue();
			assertThat(outcome.result().classification()).isNotBlank();
		}

	}

	static GuestContractProbe runGuestContractProbeUnchecked() {
		try {
			return runGuestContractProbe();
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
