/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.graalpyspike;

import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs a probe body on a daemon thread under an outer timeout, so a deadlocked GraalPy
 * context is a measured {@link Status#DEADLOCKED} outcome instead of a hung build.
 *
 * @author Ivan Rodriguez
 */
final class ProbeHarness {

	enum Status {

		COMPLETED, THREW, DEADLOCKED

	}

	record Outcome<T>(Status status, long elapsedMillis, T result, String failure) {

		boolean completed() {
			return status == Status.COMPLETED;
		}
	}

	private ProbeHarness() {
	}

	static <T> Outcome<T> run(String probe, long outerTimeoutMillis, Callable<T> body) {
		AtomicReference<T> result = new AtomicReference<>();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		Thread worker = new Thread(() -> {
			try {
				result.set(body.call());
			}
			catch (Throwable t) {
				failure.set(t);
			}
		}, "poc29-" + probe);
		worker.setDaemon(true);
		long started = System.nanoTime();
		worker.start();
		try {
			worker.join(outerTimeoutMillis);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
		long elapsed = (System.nanoTime() - started) / 1_000_000L;
		if (worker.isAlive()) {
			System.out.println("[poc29] " + probe + " => DEADLOCKED after " + elapsed + "ms (outer timeout of "
					+ outerTimeoutMillis + "ms)");
			return new Outcome<>(Status.DEADLOCKED, elapsed, null, "outer timeout after " + outerTimeoutMillis + "ms");
		}
		Throwable thrown = failure.get();
		if (thrown != null) {
			String detail = describe(thrown);
			System.out.println("[poc29] " + probe + " => THREW after " + elapsed + "ms: " + detail);
			return new Outcome<>(Status.THREW, elapsed, null, detail);
		}
		return new Outcome<>(Status.COMPLETED, elapsed, result.get(), null);
	}

	static String describe(Throwable t) {
		String message = t.getMessage();
		return (message == null || message.isBlank()) ? t.toString() : message;
	}

}
