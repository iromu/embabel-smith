/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.observe;

/**
 * What a displayed failure signal is, so a refusal never reads as a failed step.
 *
 * @author Ivan Rodriguez
 */
public enum SignalKind {

	FAILED_STEP, TIER_REFUSAL, UNREGISTERED_TOOL_GROUP, RUN_ERROR, LLM_WARNING

}
