/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.improve;

/**
 * The body of an on-demand improve request: the text to revise, the kind of text it is,
 * and the model to revise it with.
 *
 * @param text the prompt, skill document or script to improve; blank is refused.
 * @param kind one of {@link ImproveTextService#KINDS}, picking the revision goal.
 * @param model the LLM to improve with; blank uses the configured default.
 * @author Ivan Rodriguez
 */
public record ImproveTextRequest(String text, String kind, String model) {
}
