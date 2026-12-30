/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class ToolRunner {

	/** How long a group kill gets to land before the destroy pass moves on. */
	private static final long GROUP_KILL_GRACE_SECONDS = 2;

	/** How long a killed process gets to be reaped. */
	private static final long REAP_GRACE_SECONDS = 5;

	/** The session wrapper that lets a cancellation own and terminate a process group. */
	private static final String SESSION_EXECUTABLE = "setsid";

	private ToolRunner() {
	}

	public static boolean isAvailable(String executable) {
		String pathEnv = System.getenv("PATH");
		if (pathEnv == null) {
			return false;
		}
		for (String dir : pathEnv.split(java.io.File.pathSeparator)) {
			if (java.nio.file.Files.isExecutable(java.nio.file.Path.of(dir, executable))) {
				return true;
			}
		}
		return false;
	}

	public static ToolResult run(List<String> command, Path cwd, long timeoutSeconds) {
		// The command owns its session and process group when setsid is available, so a
		// cancellation can terminate the whole group instead of only the direct process.
		boolean ownedSession = isAvailable(SESSION_EXECUTABLE);
		ProcessBuilder builder = new ProcessBuilder(sessionAware(command, ownedSession));
		if (cwd != null) {
			builder.directory(cwd.toFile());
		}
		Process process = null;
		try {
			process = builder.start();
			Process running = process;
			CompletableFuture<String> out = readAsync(running.getInputStream());
			CompletableFuture<String> err = readAsync(running.getErrorStream());
			if (!running.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
				cancel(running, ownedSession);
				return new ToolResult(-1, "", "timed out after " + timeoutSeconds + "s");
			}
			return new ToolResult(running.exitValue(), out.get(10, TimeUnit.SECONDS), err.get(10, TimeUnit.SECONDS));
		}
		catch (IOException ex) {
			return new ToolResult(127, "", (ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
		catch (InterruptedException ex) {
			if (process != null) {
				cancel(process, ownedSession);
			}
			Thread.currentThread().interrupt();
			return new ToolResult(124, "", "interrupted");
		}
		catch (ExecutionException | TimeoutException ex) {
			if (process != null) {
				cancel(process, ownedSession);
			}
			return new ToolResult(124, "", "stream read failed: " + ex);
		}
	}

	// setsid execs in place unless the caller is already a group leader, which a
	// freshly started child never is, so the process keeps its identity and owns the
	// group and the session.
	private static List<String> sessionAware(List<String> command, boolean ownedSession) {
		if (!ownedSession) {
			return command;
		}
		List<String> wrapped = new ArrayList<>(command.size() + 1);
		wrapped.add(SESSION_EXECUTABLE);
		wrapped.addAll(command);
		return wrapped;
	}

	// A cancellation must end the whole tree. The group kill contains everything that
	// stayed in the owned session atomically; the descendants enumerated while the
	// parent is still alive catch the child that detached with a setsid of its own.
	private static void cancel(Process process, boolean ownedSession) {
		List<ProcessHandle> detached = process.descendants().toList();
		if (ownedSession) {
			killGroup(process.pid());
		}
		process.destroyForcibly();
		detached.forEach(ProcessHandle::destroyForcibly);
		reap(process);
	}

	private static void killGroup(long processId) {
		try {
			Process killer = new ProcessBuilder("/bin/sh", "-c", "kill -9 -" + processId).start();
			killer.waitFor(GROUP_KILL_GRACE_SECONDS, TimeUnit.SECONDS);
		}
		catch (IOException | InterruptedException ex) {
			// Best effort: the destroy pass below still covers the direct process.
		}
	}

	private static void reap(Process process) {
		try {
			process.waitFor(REAP_GRACE_SECONDS, TimeUnit.SECONDS);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	private static CompletableFuture<String> readAsync(InputStream stream) {
		return CompletableFuture.supplyAsync(() -> {
			try (stream) {
				return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
			}
			catch (IOException ex) {
				return "";
			}
		});
	}

	public record ToolResult(int exitCode, String stdout, String stderr) {
		public boolean isSuccess() {
			return this.exitCode == 0;
		}
	}

}
