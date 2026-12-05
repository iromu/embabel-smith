/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;

/**
 * The engine the switch selected, with each call written down and its output bounded. The
 * engine is the one place a script call is unavoidably visible to a Java host, and the
 * last place its output exists as one value.
 *
 * See docs/architecture/runtime.md §Scripts for why the recording and the ceiling both
 * sit here rather than in the platform.
 *
 * @author Ivan Rodriguez
 */
public final class RecordingScriptExecutionEngine implements SkillScriptExecutionEngine {

	/** A generous reading of "the model can read this", not a page limit. */
	public static final int DEFAULT_OUTPUT_CAP = 16_000;

	private final SkillScriptExecutionEngine delegate;

	private final ScriptCallLog calls;

	private final int outputCap;

	private final SuccessRewriter rewriter;

	/**
	 * Wraps the engine a selection installed, with the default ceiling on output.
	 * @param delegate the engine that actually runs scripts
	 * @param calls where each call is written
	 */
	public RecordingScriptExecutionEngine(SkillScriptExecutionEngine delegate, ScriptCallLog calls) {
		this(delegate, calls, DEFAULT_OUTPUT_CAP);
	}

	/**
	 * Wraps the engine with a chosen ceiling.
	 * @param delegate the engine that actually runs scripts
	 * @param calls where each call is written
	 * @param outputCap characters one call may hand over; zero or less leaves it uncapped
	 */
	public RecordingScriptExecutionEngine(SkillScriptExecutionEngine delegate, ScriptCallLog calls, int outputCap) {
		this(delegate, calls, outputCap, RecordingScriptExecutionEngine::shortened);
	}

	/**
	 * The rewriter is a parameter so the branch where shortening is impossible is
	 * assertable rather than argued about.
	 * @param delegate the engine that actually runs scripts
	 * @param calls where each call is written
	 * @param outputCap characters one call may hand over
	 * @param rewriter how a printed result is shortened
	 */
	RecordingScriptExecutionEngine(SkillScriptExecutionEngine delegate, ScriptCallLog calls, int outputCap,
			SuccessRewriter rewriter) {
		this.delegate = delegate;
		this.calls = calls;
		this.outputCap = outputCap;
		this.rewriter = rewriter;
	}

	/**
	 * The engine underneath, which is the one the switch named.
	 * @return the wrapped engine, which is the one the switch named
	 */
	public SkillScriptExecutionEngine delegate() {
		return this.delegate;
	}

	/**
	 * The ceiling this engine actually applies, so a run can report the number in force.
	 * @return characters one call may hand over; zero or less leaves output uncapped
	 */
	public int outputCap() {
		return this.outputCap;
	}

	@Override
	public Set<ScriptLanguage> supportedLanguages() {
		return this.delegate.supportedLanguages();
	}

	@Override
	public ScriptExecutionResult.Denied validate(SkillScript script) {
		return this.delegate.validate(script);
	}

	@Override
	public ScriptExecutionResult execute(SkillScript script, List<String> args, String stdin,
			List<? extends Path> inputFiles) {
		long started = System.nanoTime();
		ScriptExecutionResult result = capped(this.delegate.execute(script, args, stdin, inputFiles));
		this.calls.record(script.getSkillName(), script.getToolName(), this.delegate.getClass().getSimpleName(),
				status(result), (System.nanoTime() - started) / 1_000_000);
		return result;
	}

	/**
	 * A result that cannot be rewritten passes through untouched and the run says so: a
	 * ceiling quietly not in force is worse than no ceiling at all.
	 * @param result what the delegate returned
	 * @return the same result when it fits, is not a printed result, or cannot be
	 * rewritten
	 */
	private ScriptExecutionResult capped(ScriptExecutionResult result) {
		if (!(result instanceof ScriptExecutionResult.Success succeeded) || this.outputCap <= 0) {
			return result;
		}
		if (succeeded.getStdout().length() + succeeded.getStderr().length() <= this.outputCap) {
			return result;
		}
		ScriptExecutionResult.Success shortened = this.rewriter.shorten(succeeded, this.outputCap);
		if (shortened == null) {
			this.calls.outputUncapped(succeeded.getStdout().length() + succeeded.getStderr().length());
			return result;
		}
		return shortened;
	}

	/**
	 * The sentence naming the cut lands in whichever stream was long enough to be cut.
	 * @param succeeded what the engine returned
	 * @param cap characters to keep
	 * @return the rewritten result, or {@code null} when the platform offers no way to
	 * build one
	 */
	private static ScriptExecutionResult.Success shortened(ScriptExecutionResult.Success succeeded, int cap) {
		String stdout = succeeded.getStdout();
		String stderr = succeeded.getStderr();
		boolean stdoutCut = stdout.length() > cap;
		int room = stdoutCut ? 0 : cap - Math.min(stdout.length(), cap);
		String keptErr = stderr.substring(0, Math.min(stderr.length(), room));
		boolean stderrCut = keptErr.length() < stderr.length();
		String said = "\n=== output truncated: " + (stdout.length() + stderr.length()) + " characters printed, "
				+ "showing the first "
				+ (stdoutCut ? Math.min(stdout.length(), cap) + keptErr.length() : keptErr.length()) + " ===";
		try {
			Method copy = copyMethod();
			if (copy == null) {
				return null;
			}
			copy.setAccessible(true);
			return (ScriptExecutionResult.Success) copy.invoke(succeeded,
					stdoutCut ? stdout.substring(0, Math.min(stdout.length(), cap)) + said : stdout,
					stderrCut ? keptErr + said : stderr, Integer.valueOf(succeeded.getExitCode()), duration(succeeded),
					succeeded.getArtifacts());
		}
		catch (ReflectiveOperationException | RuntimeException ex) {
			return null;
		}
	}

	/**
	 * Matched by what it takes and returns, never by the mangled spelling, so a platform
	 * rename trips the pin-test instead of uncapping runs.
	 * @return the method, or {@code null} when this platform version has no such shape
	 */
	private static Method copyMethod() {
		for (Method candidate : ScriptExecutionResult.Success.class.getDeclaredMethods()) {
			if (candidate.getReturnType().equals(ScriptExecutionResult.Success.class)
					&& java.util.Arrays.equals(candidate.getParameterTypes(),
							new Class<?>[] { String.class, String.class, int.class, long.class, List.class })) {
				return candidate;
			}
		}
		return null;
	}

	/**
	 * The duration to carry into the copy, read the same way — by shape, not spelling.
	 * @param succeeded what the engine returned
	 * @return the encoded duration to hand back unchanged
	 * @throws ReflectiveOperationException when the platform has no duration reader to
	 * find
	 */
	private static long duration(ScriptExecutionResult.Success succeeded) throws ReflectiveOperationException {
		for (Method candidate : ScriptExecutionResult.Success.class.getDeclaredMethods()) {
			if (candidate.getName().startsWith("getDuration") && candidate.getParameterCount() == 0
					&& candidate.getReturnType().equals(long.class)) {
				candidate.setAccessible(true);
				return ((Long) candidate.invoke(succeeded)).longValue();
			}
		}
		throw new NoSuchMethodException("no duration reader on " + ScriptExecutionResult.Success.class.getName());
	}

	/**
	 * The outcome as the engine put it, with nothing read into it that the engine did not
	 * say.
	 * @param result what the delegate returned
	 * @return the status fragment of the recorded line
	 */
	private static String status(ScriptExecutionResult result) {
		if (result instanceof ScriptExecutionResult.Success succeeded) {
			return "exit " + succeeded.getExitCode();
		}
		if (result instanceof ScriptExecutionResult.Failure failed) {
			StringBuilder text = new StringBuilder("failed");
			if (failed.getTimedOut()) {
				text.append(" (timed out)");
			}
			if (failed.getExitCode() != null) {
				text.append(" exit ").append(failed.getExitCode());
			}
			return text.toString();
		}
		if (result instanceof ScriptExecutionResult.Denied denied) {
			return "denied: " + denied.getReason();
		}
		return result.getClass().getSimpleName();
	}

	/**
	 * How a successful result is cut down to the ceiling, named so that the branch where
	 * it cannot be done is something a test can ask for.
	 */
	@FunctionalInterface
	interface SuccessRewriter {

		/**
		 * Cut the printed part of a result down to the ceiling.
		 * @param succeeded what the engine returned
		 * @param cap how many characters may be kept
		 * @return the shortened result, or {@code null} when it cannot be built
		 */
		ScriptExecutionResult.Success shorten(ScriptExecutionResult.Success succeeded, int cap);

	}

}
