/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.embabel.agent.api.tool.Tool;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Not embabel-agent-code's BashTools: no time limit there, and a hung command would
 * silently eat the run's interaction timeout.
 *
 * @author Ivan Rodriguez
 */
public final class CommandTool {

	/** The tool name a model calls. */
	public static final String RUN_COMMAND = "runCommand";

	/** The argument carrying the command line. */
	public static final String COMMAND = "command";

	/** The optional argument carrying a working directory, relative to the run root. */
	public static final String WORKING_DIRECTORY = "workingDirectory";

	/** The description a model reads for {@link #RUN_COMMAND}. */
	private static final String DESCRIPTION = "Run a shell command with bash -lc in the run's working directory "
			+ "and report its exit code, standard output and standard error. Output longer than the allowance is "
			+ "truncated and says so. The command is the whole command line; the working directory is optional and "
			+ "must stay inside the run root.";

	private static final String COMMAND_DESCRIPTION = "The command line to run, passed to bash -lc.";

	private static final String WORKING_DIRECTORY_DESCRIPTION = "Optional directory to run in, relative to the run "
			+ "root. A directory outside the run root is refused.";

	/** How long to let a killed command take to actually die before giving up on it. */
	private static final Duration KILL_GRACE = Duration.ofSeconds(5);

	/** How long to wait for the output readers after the process is gone. */
	private static final Duration READ_GRACE = Duration.ofSeconds(5);

	// Not an exit code: a command killed at the limit never exited.
	static final int NO_EXIT_CODE = -1;

	private static final ObjectMapper JSON = new ObjectMapper();

	private CommandTool() {
	}

	public static Tool tool(RunRoot root, Duration timeout, int maxOutputChars) {
		return Tool.Companion.of(RUN_COMMAND, DESCRIPTION,
				Tool.InputSchema.of(Tool.Parameter.string(COMMAND, COMMAND_DESCRIPTION, true),
						Tool.Parameter.string(WORKING_DIRECTORY, WORKING_DIRECTORY_DESCRIPTION, false)),
				Tool.Metadata.DEFAULT, (Tool.Function) (arguments) -> call(root, timeout, maxOutputChars, arguments));
	}

	static Tool.Result call(RunRoot root, Duration timeout, int maxOutputChars, String arguments) {
		String command = text(argument(arguments, COMMAND));
		if (command.isBlank()) {
			return Tool.Result.error(RUN_COMMAND + " needs the '" + COMMAND + "' argument: the command line to run.");
		}
		String named = text(argument(arguments, WORKING_DIRECTORY));
		final Path directory;
		try {
			directory = root.resolve(named);
		}
		catch (RunRoot.EscapesRootException ex) {
			return Tool.Result.error(ex.getMessage());
		}
		return Tool.Result.text(render(run(command, directory, timeout, maxOutputChars), root, named));
	}

	// Streams are read on their own threads so a pipe that fills cannot stall the limit,
	// and a command that outlives it loses its whole process tree, not only its shell.
	public static Outcome run(String command, Path directory, Duration timeout, int maxOutputChars) {
		ProcessBuilder builder = new ProcessBuilder(List.of("bash", "-lc", command)).directory(directory.toFile());
		// The cancellation paths below reach the live tree, so the handles live outside
		// the try.
		Process process = null;
		Thread out = null;
		Thread err = null;
		try {
			process = builder.start();
			AtomicReference<Captured> stdout = new AtomicReference<>(Captured.EMPTY);
			AtomicReference<Captured> stderr = new AtomicReference<>(Captured.EMPTY);
			out = reading(process.getInputStream(), stdout, maxOutputChars);
			err = reading(process.getErrorStream(), stderr, maxOutputChars);
			boolean withinLimit = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
			int exitCode = NO_EXIT_CODE;
			if (withinLimit) {
				exitCode = process.exitValue();
			}
			else {
				killTree(process);
				// Timed out is about the limit, not the kill: a corpse that took the
				// grace period is still timed out.
				boolean reaped = process.waitFor(KILL_GRACE.toMillis(), TimeUnit.MILLISECONDS);
				exitCode = reaped ? process.exitValue() : NO_EXIT_CODE;
			}
			joined(out);
			joined(err);
			return new Outcome(exitCode, !withinLimit, stdout.get(), stderr.get());
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Failed to start '" + command + "' in " + directory, ex);
		}
		catch (InterruptedException ex) {
			cancelTree(process, out, err);
			Thread.currentThread().interrupt();
			return new Outcome(NO_EXIT_CODE, true, Captured.EMPTY,
					new Captured("interrupted while waiting for the command: " + ex.getMessage(), 0, false));
		}
	}

	static String render(Outcome outcome, RunRoot root, String named) {
		StringBuilder text = new StringBuilder();
		text.append("exit code: ").append(exitCode(outcome)).append('\n');
		text.append("timed out: ").append(outcome.timedOut() ? "yes, killed at the limit" : "no").append('\n');
		text.append("working directory: ")
			.append(named.isBlank() ? root + " (the run root)" : root + " / " + named)
			.append('\n');
		text.append("stdout:\n").append(stream(outcome.stdout(), "stdout"));
		text.append("stderr:\n").append(stream(outcome.stderr(), "stderr"));
		return text.toString();
	}

	// A command the limit ended never exited, so the line says so rather than inventing
	// a code.
	private static String exitCode(Outcome outcome) {
		if (outcome.exitCode() == NO_EXIT_CODE) {
			return "none (killed at the limit)";
		}
		return String.valueOf(outcome.exitCode());
	}

	private static String stream(Captured captured, String name) {
		String kept = captured.text();
		if (!captured.truncated()) {
			return kept + "\n";
		}
		return kept + "\n[" + name + " truncated: kept " + kept.length() + " of " + captured.totalChars()
				+ " characters, dropped " + (captured.totalChars() - kept.length()) + "]\n";
	}

	// A compound bash command leaves children behind, and a surviving sleep holding the
	// pipes would hold the readers with it.
	private static void killTree(Process process) {
		process.descendants().forEach(ProcessHandle::destroyForcibly);
		process.destroyForcibly();
	}

	// Cancellation must not outrun the cancellation: the tree is killed and reaped and
	// the readers are joined within their bound before the interrupted outcome goes out.
	private static void cancelTree(Process process, Thread out, Thread err) {
		if (process == null) {
			return;
		}
		killTree(process);
		try {
			process.waitFor(KILL_GRACE.toMillis(), TimeUnit.MILLISECONDS);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
		if (out != null) {
			joined(out);
		}
		if (err != null) {
			joined(err);
		}
	}

	private static Thread reading(InputStream stream, AtomicReference<Captured> sink, int maxOutputChars) {
		Thread reader = new Thread(() -> sink.compareAndSet(Captured.EMPTY, capture(stream, maxOutputChars)),
				"embabel-smith-tools-coding-reader");
		reader.setDaemon(true);
		reader.start();
		return reader;
	}

	private static void joined(Thread reader) {
		try {
			reader.join(READ_GRACE.toMillis());
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	// Draining past the allowance keeps the count that makes truncation a statement
	// rather than a shortened answer.
	static Captured capture(InputStream stream, int maxOutputChars) {
		StringBuilder kept = new StringBuilder();
		int total = 0;
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
			char[] buffer = new char[8192];
			int read;
			while ((read = reader.read(buffer)) != -1) {
				total += read;
				if (kept.length() < maxOutputChars) {
					int room = Math.max(0, maxOutputChars - kept.length());
					kept.append(buffer, 0, Math.min(read, room));
				}
			}
		}
		catch (IOException ex) {
			String failed = "[failed to read the stream: " + ex.getMessage() + "]";
			return new Captured((kept.length() != 0) ? kept.toString() : failed, total, kept.length() < total);
		}
		return new Captured(kept.toString(), total, kept.length() < total);
	}

	private static JsonNode argument(String arguments, String name) {
		if (arguments == null || arguments.isBlank()) {
			return null;
		}
		try {
			JsonNode root = JSON.readTree(arguments);
			return root.isObject() ? root.get(name) : null;
		}
		catch (RuntimeException ex) {
			return null;
		}
	}

	private static String text(JsonNode node) {
		if (node == null || node.isNull() || !node.isValueNode()) {
			return "";
		}
		return node.asString();
	}

	public record Outcome(int exitCode, boolean timedOut, Captured stdout, Captured stderr) {
	}

	public record Captured(String text, int totalChars, boolean truncated) {

		/** A stream from which nothing was read. */
		static final Captured EMPTY = new Captured("", 0, false);

	}

}
