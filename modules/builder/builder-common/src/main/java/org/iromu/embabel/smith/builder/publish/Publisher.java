/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.publish;

import java.io.IOException;

import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.specformat.model.AgentSpec;

public interface Publisher extends AutoCloseable {

	PublishResult publish(Publishable unit, boolean overwrite, boolean push) throws IOException;

	default PublishResult publish(AgentSpec pack, LifecycleMetadata lifecycle, boolean overwrite, boolean push)
			throws IOException {
		return publish(new AgentSpecPublishable(pack, lifecycle), overwrite, push);
	}

	/** Releases any temporary resources (e.g. the git working tree). */
	@Override
	default void close() {
	}

}
