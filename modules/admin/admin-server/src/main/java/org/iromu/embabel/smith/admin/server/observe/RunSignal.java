/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.observe;

/**
 * One failure or warning signal on a run: its kind, the detail that names it, and — for a
 * trust-tier refusal — the tier that refused.
 *
 * @author Ivan Rodriguez
 */
public record RunSignal(SignalKind kind, String detail, String tier) {

}
