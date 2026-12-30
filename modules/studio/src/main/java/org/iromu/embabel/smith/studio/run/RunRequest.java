/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.run;

// A pinned model outranks a pinned role — the platform resolves criteria > model > role —
// so the two pins travel together and the platform's precedence settles which one runs.
public record RunRequest(String source, String goal, String input, String planner, String trustTier, String model,
		String role) {
}
