/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.compose;

public record ComposeResponse(boolean ok, String specName, String goal, PublishInfo published, LifecycleInfo lifecycle,
		String error) {

	public static ComposeResponse published(String specName, String goal, PublishInfo published,
			LifecycleInfo lifecycle) {
		return new ComposeResponse(true, specName, goal, published, lifecycle, null);
	}

	public static ComposeResponse failed(String error) {
		return new ComposeResponse(false, null, null, null, null, error);
	}
}
