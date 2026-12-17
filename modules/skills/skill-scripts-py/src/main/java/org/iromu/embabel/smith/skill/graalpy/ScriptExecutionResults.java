/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.graalpy;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;

import com.embabel.agent.skills.script.ScriptArtifact;
import com.embabel.agent.skills.script.ScriptExecutionResult;
import kotlin.time.Duration;
import kotlin.time.DurationKt;
import kotlin.time.DurationUnit;

/**
 * Embabel's result constructors are private to Kotlin; reflection is Java's only door.
 *
 * @author Ivan Rodriguez
 */
final class ScriptExecutionResults {

	private static final Constructor<ScriptExecutionResult.Success> SUCCESS;

	private static final Constructor<ScriptExecutionResult.Failure> FAILURE;

	private static final Method DURATION_BOX;

	static {
		try {
			SUCCESS = ScriptExecutionResult.Success.class.getDeclaredConstructor(String.class, String.class, int.class,
					long.class, List.class);
			SUCCESS.setAccessible(true);
			FAILURE = ScriptExecutionResult.Failure.class.getDeclaredConstructor(String.class, String.class,
					Integer.class, boolean.class, Duration.class);
			FAILURE.setAccessible(true);
			DURATION_BOX = Duration.class.getDeclaredMethod("box-impl", long.class);
			DURATION_BOX.setAccessible(true);
		}
		catch (NoSuchMethodException ex) {
			throw new ExceptionInInitializerError("Embabel ScriptExecutionResult constructors not found: " + ex);
		}
	}

	/**
	 * Utility class — static API only.
	 */
	private ScriptExecutionResults() {
	}

	static ScriptExecutionResult success(String stdout, String stderr, int exitCode, long durationMillis,
			List<ScriptArtifact> artifacts) {
		try {
			return SUCCESS.newInstance(stdout, stderr, exitCode, encode(durationMillis), artifacts);
		}
		catch (ReflectiveOperationException ex) {
			throw new IllegalStateException("Failed to build ScriptExecutionResult.Success", ex);
		}
	}

	static ScriptExecutionResult failure(String error, String stderr, Integer exitCode, boolean timedOut,
			long durationMillis) {
		try {
			return FAILURE.newInstance(error, stderr, exitCode, timedOut, box(encode(durationMillis)));
		}
		catch (ReflectiveOperationException ex) {
			throw new IllegalStateException("Failed to build ScriptExecutionResult.Failure", ex);
		}
	}

	private static long encode(long durationMillis) {
		return DurationKt.toDuration(durationMillis, DurationUnit.MILLISECONDS);
	}

	private static Object box(long encoded) throws ReflectiveOperationException {
		return DURATION_BOX.invoke(null, encoded);
	}

}
