/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified.dto;

import java.util.List;

/**
 * The model-dependent result of compiling a natural-language description into a draft.
 *
 * @author Ivan Rodriguez
 */
public record AuthorDraft(String goalName, String goalOutputType, boolean goalExport, List<ActionInfo> actions,
		String qualityVerdict, boolean degenerate, String qualityReason, List<String> issues) {
}
