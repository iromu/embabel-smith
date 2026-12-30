/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.compose;

import org.iromu.embabel.smith.builder.publish.PublishResult;

/**
 * Where a spec was published (mirrors {@code PublishResult}).
 *
 * @param location where the spec was published.
 * @param pushed whether it was pushed to a remote.
 * @author Ivan Rodriguez
 */
public record PublishInfo(String location, boolean pushed) {

	public static PublishInfo of(PublishResult result) {
		return new PublishInfo(result.location(), result.pushed());
	}
}
