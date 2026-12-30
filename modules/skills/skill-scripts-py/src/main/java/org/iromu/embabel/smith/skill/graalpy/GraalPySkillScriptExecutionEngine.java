/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.graalpy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.embabel.agent.skills.script.ScriptArtifact;
import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.EnvironmentAccess;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.ResourceLimits;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.io.FileSystem;
import org.graalvm.polyglot.io.IOAccess;

/**
 * Runs a skill's Python script inside the host JVM; Embabel's own engines refuse or leave
 * it.
 *
 * @author Ivan Rodriguez
 */
public final class GraalPySkillScriptExecutionEngine implements SkillScriptExecutionEngine {

	/** The engine's identity in a report. */
	public static final String NAME = "graalpy-in-jvm";

	/** The polyglot language name GraalPy registers under. */
	private static final String LANG = "python";

	/** Default wall-clock limit for one script run. */
	public static final long DEFAULT_TIMEOUT_MILLIS = 5_000L;

	/**
	 * Default guest statement count — the deterministic sibling of the wall-clock limit,
	 * and the one that holds on a loaded machine.
	 */
	public static final long DEFAULT_STATEMENT_LIMIT = 25_000_000L;

	/**
	 * Default cap on captured stdout plus stderr per run, so a script cannot flood a
	 * prompt.
	 */
	public static final int DEFAULT_MAX_OUTPUT_CHARS = 100_000;

	/** Default cap on the size of a script this engine is willing to read. */
	public static final long DEFAULT_MAX_SCRIPT_BYTES = 512_000L;

	/**
	 * The guest contract the engine installs before the script body runs.
	 * {@code sys.exit} is routed through {@link Bridge} so an exit unwinds as a host
	 * signal the engine reads, exactly as the GraalJS engine routes {@code process.exit};
	 * {@code sys.argv}, {@code sys.stdin} and {@code INPUT_DIR} are the CLI surface a
	 * skill script is written against. The only host object reachable from guest code is
	 * that {@link Bridge}.
	 */
	private static final String PREAMBLE = """
			import io
			import os
			import sys

			def __smith_exit(code=0):
			    if code is None:
			        code = 0
			    elif not isinstance(code, int):
			        print(code, file=sys.stderr)
			        code = 1
			    __smith_bridge.exit(int(code))

			sys.exit = __smith_exit
			sys.argv = __smith_argv
			sys.stdin = io.StringIO(__smith_stdin)
			os.environ["INPUT_DIR"] = __smith_input_dir
			os.environ["OUTPUT_DIR"] = __smith_output_dir
			""";

	private static final Set<ScriptLanguage> SUPPORTED = Set.of(ScriptLanguage.PYTHON);

	private final long timeoutMillis;

	private final long statementLimit;

	private final int maxOutputChars;

	private final long maxScriptBytes;

	private final Path workDir;

	public GraalPySkillScriptExecutionEngine(long timeoutMillis, long statementLimit, int maxOutputChars,
			long maxScriptBytes, Path workDir) {
		this.timeoutMillis = timeoutMillis;
		this.statementLimit = statementLimit;
		this.maxOutputChars = maxOutputChars;
		this.maxScriptBytes = maxScriptBytes;
		this.workDir = workDir;
	}

	/**
	 * Create an engine with the default limits and the system temp directory as the
	 * parent of each run's output and staged-input directories.
	 */
	public GraalPySkillScriptExecutionEngine() {
		this(DEFAULT_TIMEOUT_MILLIS, DEFAULT_STATEMENT_LIMIT, DEFAULT_MAX_OUTPUT_CHARS, DEFAULT_MAX_SCRIPT_BYTES,
				Path.of(System.getProperty("java.io.tmpdir")));
	}

	@Override
	public Set<ScriptLanguage> supportedLanguages() {
		return SUPPORTED;
	}

	@Override
	public ScriptExecutionResult.Denied validate(SkillScript script) {
		if (!SUPPORTED.contains(script.getLanguage())) {
			return new ScriptExecutionResult.Denied(NAME + " runs Python only; this script is " + script.getLanguage());
		}
		Path path = script.getScriptPath();
		if (!Files.isRegularFile(path)) {
			return new ScriptExecutionResult.Denied("Script not found: " + path);
		}
		try {
			long size = Files.size(path);
			if (size > this.maxScriptBytes) {
				return new ScriptExecutionResult.Denied(
						"Script is " + size + " bytes, over the " + this.maxScriptBytes + " byte limit");
			}
		}
		catch (IOException ex) {
			return new ScriptExecutionResult.Denied("Could not stat script " + path + ": " + ex.getMessage());
		}
		return null;
	}

	@Override
	public ScriptExecutionResult execute(SkillScript script, List<String> args, String stdin,
			List<? extends Path> inputFiles) {
		ScriptExecutionResult.Denied denied = validate(script);
		if (denied != null) {
			return denied;
		}

		String source;
		try {
			source = Files.readString(script.getScriptPath(), StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			return ScriptExecutionResults.failure("Could not read script: " + ex.getMessage(), "", 1, false, 0L);
		}

		Path outputDir = createOutputDir(script);
		Path stagedDir = createStagedDir(script, inputFiles);
		// One budget across both streams: the documented cap is on the combined
		// captured output, so two independent caps would each retain the full amount.
		OutputBudget budget = new OutputBudget(this.maxOutputChars);
		CappedOutputStream stdout = new CappedOutputStream(budget);
		CappedOutputStream stderr = new CappedOutputStream(budget);
		Bridge bridge = new Bridge();
		AtomicBoolean timedOut = new AtomicBoolean();

		// A bare custom FileSystem starves GraalPy's internal resource loading (the
		// stdlib
		// fails to import), so the scoped filesystem must be wrapped with
		// allowInternalResources. allowHostFileAccess and fileSystem are mutually
		// exclusive on the builder, so the scoped filesystem is the only IO granted.
		IOAccess io = IOAccess.newBuilder()
			.fileSystem(FileSystem
				.allowInternalResources(new SkillScriptFileSystem(script.getBasePath(), stagedDir, outputDir)))
			.build();

		Context.Builder builder = Context.newBuilder(LANG)
			.allowHostAccess(HostAccess.EXPLICIT)
			.allowHostClassLookup((name) -> false)
			.allowCreateThread(false)
			.allowNativeAccess(false)
			.allowCreateProcess(false)
			.allowEnvironmentAccess(EnvironmentAccess.NONE)
			.allowIO(io)
			// On a plain JDK Truffle emits its interpreter-only warning into this
			// context's err stream at an unpredictable moment; the captured stderr
			// must hold only the script's own output.
			.option("engine.WarnInterpreterOnly", "false")
			.out(stdout)
			.err(stderr);
		if (this.statementLimit > 0) {
			builder.resourceLimits(ResourceLimits.newBuilder().statementLimit(this.statementLimit, null).build());
		}

		long started = System.nanoTime();
		Context context = builder.build();
		Thread watchdog = startWatchdog(context, timedOut);
		int exitCode = 0;
		try {
			bind(context, script, args, stdin, bridge, stagedDir, outputDir);
			context.eval(compile(PREAMBLE, "skill-preamble.py"));
			context.eval(compile(source, script.getScriptPath().toString()));
		}
		catch (PolyglotException ex) {
			ScriptExit exit = scriptExit(ex);
			if (exit != null) {
				exitCode = exit.getCode();
			}
			else {
				long took = elapsed(started);
				// The statement limit cancels the execution too, so it has to be tested
				// before the watchdog's own cancellation or it would be reported as time.
				if (ex.isResourceExhausted()) {
					return ScriptExecutionResults.failure(
							"Script exceeded the statement limit of " + this.statementLimit + ": " + ex.getMessage(),
							stderr.text(), null, true, took);
				}
				if (timedOut.get() || ex.isCancelled()) {
					return ScriptExecutionResults.failure("Script exceeded the " + this.timeoutMillis + "ms time limit",
							stderr.text(), null, true, took);
				}
				return ScriptExecutionResults.failure(describe(ex), stderr.text(), 1, false, took);
			}
		}
		catch (RuntimeException ex) {
			return ScriptExecutionResults.failure(ex.toString(), stderr.text(), 1, false, elapsed(started));
		}
		finally {
			watchdog.interrupt();
			closeQuietly(context);
			stdout.closeQuietly();
			stderr.closeQuietly();
		}

		int reported = (bridge.requestedExitCode >= 0) ? bridge.requestedExitCode : exitCode;
		return ScriptExecutionResults.success(stdout.text(), stderr.text(), reported, elapsed(started),
				collectArtifacts(outputDir));
	}

	private void bind(Context context, SkillScript script, List<String> args, String stdin, Bridge bridge,
			Path stagedDir, Path outputDir) {
		Value bindings = context.getBindings(LANG);
		// Built guest-side so the script receives a real Python list rather than a host
		// proxy: `sys.argv[1:]` has to slice, and on a proxy it does not.
		Value argv = context.eval(LANG, "[]");
		Value append = argv.getMember("append");
		if (append != null) {
			append.execute(script.getFileName());
			for (String arg : (args != null) ? args : List.<String>of()) {
				append.execute(arg);
			}
		}
		bindings.putMember("__smith_argv", argv);
		bindings.putMember("__smith_stdin", (stdin != null) ? stdin : "");
		bindings.putMember("__smith_input_dir", stagedDir.toString());
		bindings.putMember("__smith_output_dir", outputDir.toString());
		bindings.putMember("__smith_bridge", bridge);
	}

	private Thread startWatchdog(Context context, AtomicBoolean timedOut) {
		Thread watchdog = new Thread(() -> {
			try {
				Thread.sleep(this.timeoutMillis);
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
				// Cancelling a context that already finished is expected.
			}
		}, "embabel-smith-skill-script-watchdog");
		watchdog.setDaemon(true);
		watchdog.start();
		return watchdog;
	}

	private static void closeQuietly(Context context) {
		try {
			context.close(false);
		}
		catch (RuntimeException ignored) {
			// A cancelled context throws on close; the run's outcome is already decided.
		}
	}

	private static Source compile(String source, String name) {
		try {
			return Source.newBuilder(LANG, source, name).build();
		}
		catch (IOException ex) {
			throw new IllegalStateException("Could not compile " + name + ": " + ex.getMessage(), ex);
		}
	}

	/**
	 * An exit arrives as the host {@link ScriptExit} the bridge threw, wrapped by the
	 * guest; the whole chain is walked.
	 */
	private static ScriptExit scriptExit(PolyglotException ex) {
		Throwable host = ex.isHostException() ? ex.asHostException() : ex;
		for (Throwable cause = host; cause != null; cause = cause.getCause()) {
			if (cause instanceof ScriptExit exit) {
				return exit;
			}
			if (cause.getCause() == cause) {
				break;
			}
		}
		return null;
	}

	/** A failed script's description is the guest's own message, never a Java stack. */
	private static String describe(PolyglotException ex) {
		String message = ex.getMessage();
		return (message == null || message.isBlank()) ? ex.getClass().getSimpleName() : message;
	}

	private Path createOutputDir(SkillScript script) {
		try {
			String prefix = script.getSkillName() + "-" + script.getFileName().replaceAll("[^A-Za-z0-9._-]", "_") + "-";
			return Files.createTempDirectory(this.workDir, prefix);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to create the artifact output directory: " + ex.getMessage(), ex);
		}
	}

	/**
	 * The guest reads its inputs from the directory {@code INPUT_DIR} names, so the
	 * staged input files are materialised — copied by name into a fresh per-run directory
	 * — rather than addressed one by one the way the GraalJS engine's bridge does.
	 */
	private Path createStagedDir(SkillScript script, List<? extends Path> inputFiles) {
		try {
			Path dir = Files.createTempDirectory(this.workDir, script.getSkillName() + "-input-");
			if (inputFiles != null) {
				for (Path file : inputFiles) {
					if (Files.isRegularFile(file)) {
						Files.copy(file, dir.resolve(file.getFileName().toString()),
								StandardCopyOption.REPLACE_EXISTING);
					}
				}
			}
			return dir;
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to create the staged input directory: " + ex.getMessage(), ex);
		}
	}

	private static List<ScriptArtifact> collectArtifacts(Path outputDir) {
		if (!Files.isDirectory(outputDir)) {
			return List.of();
		}
		List<ScriptArtifact> artifacts = new ArrayList<>();
		try (var paths = Files.list(outputDir)) {
			for (Path file : paths.filter(Files::isRegularFile).sorted().toList()) {
				artifacts.add(new ScriptArtifact(file.getFileName().toString(), file,
						ScriptArtifact.Companion.inferMimeType(file.getFileName().toString()), Files.size(file),
						UUID.randomUUID().toString(), Instant.now()));
			}
		}
		catch (IOException ex) {
			return List.of();
		}
		return artifacts;
	}

	private static long elapsed(long startedNanos) {
		return (System.nanoTime() - startedNanos) / 1_000_000L;
	}

	/**
	 * Carries no stack trace on purpose: an exit is not an error.
	 *
	 * @author Ivan Rodriguez
	 */
	public static final class ScriptExit extends RuntimeException {

		private final int code;

		ScriptExit(int code) {
			super("sys.exit(" + code + ")", null, false, false);
			this.code = code;
		}

		/**
		 * The exit code the script asked for.
		 * @return the code passed to {@code sys.exit}
		 */
		public int getCode() {
			return this.code;
		}

	}

	/**
	 * The only host object a skill script can reach.
	 *
	 * @author Ivan Rodriguez
	 */
	public final class Bridge {

		private int requestedExitCode = -1;

		/**
		 * Stop the script with an exit code.
		 * @param code the exit code to report
		 */
		@HostAccess.Export
		public void exit(int code) {
			this.requestedExitCode = code;
			throw new ScriptExit(code);
		}

	}

	/**
	 * The combined output budget: stdout and stderr draw from one pool, so the retained
	 * payload is bounded by {@code maxChars} together, the way the cap is documented.
	 *
	 * @author Ivan Rodriguez
	 */
	static final class OutputBudget {

		private final int maxChars;

		private int retained;

		OutputBudget(int maxChars) {
			this.maxChars = maxChars;
		}

		/**
		 * Claims as much of the remaining budget as the caller asks for.
		 * @return how many bytes the caller may keep from {@code wanted}
		 */
		synchronized int claim(int wanted) {
			int accepted = Math.min(wanted, Math.max(this.maxChars - this.retained, 0));
			this.retained += accepted;
			return accepted;
		}

		int maxChars() {
			return this.maxChars;
		}

	}

	/**
	 * Stops accepting bytes once the shared budget is spent so a script cannot flood the
	 * prompt.
	 *
	 * @author Ivan Rodriguez
	 */
	static final class CappedOutputStream extends OutputStream {

		private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

		private final OutputBudget budget;

		private boolean truncated;

		CappedOutputStream(OutputBudget budget) {
			this.budget = budget;
		}

		@Override
		public synchronized void write(int b) {
			if (this.budget.claim(1) > 0) {
				this.buffer.write(b);
			}
			else {
				this.truncated = true;
			}
		}

		@Override
		public synchronized void write(byte[] bytes, int offset, int length) {
			int accepted = this.budget.claim(length);
			if (accepted > 0) {
				this.buffer.write(bytes, offset, accepted);
			}
			if (accepted < length) {
				this.truncated = true;
			}
		}

		String text() {
			String text = this.buffer.toString(StandardCharsets.UTF_8);
			return this.truncated ? text + "\n... [output truncated at " + this.budget.maxChars() + " chars]" : text;
		}

		void closeQuietly() {
			try {
				this.buffer.close();
			}
			catch (IOException ignored) {
				// ByteArrayOutputStream.close() is a no-op.
			}
		}

	}

}
