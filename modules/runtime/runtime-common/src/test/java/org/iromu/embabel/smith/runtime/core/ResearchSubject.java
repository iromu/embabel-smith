/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

/**
 * A JVM domain type standing in for a pack's declared starting input — the kind of
 * domain-typed entry the run path must supply beyond {@code UserInput}. Jackson
 * deserializes the run's string into it, so a domain-typed entry point runs from the
 * run's input.
 *
 * @author Ivan Rodriguez
 */
public record ResearchSubject(String topic) {
}
