/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

import java.util.List;

public record IterationInfo(boolean ran, int candidates, List<String> publishedSpecs, List<String> queuedSpecs,
		boolean autoPublish, String errorCode, String error) {
}
