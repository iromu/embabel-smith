/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.publish;

import java.io.IOException;
import java.nio.file.Path;

import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleStamper;
import org.iromu.embabel.smith.builder.specdiagram.SpecDiagramRefresh;
import org.iromu.embabel.smith.specformat.io.MultiAgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

/**
 * A composed process as a {@link Publishable}: the process manifest with one directory
 * per agent spec, plus the {@code lifecycle.yml} sidecar the whole published process
 * carries. Because the specs land as ordinary spec directories under one parent, a source
 * pointed at the published directory ingests them as the multi-spec world the runtime
 * already composes.
 *
 * @author Ivan Rodriguez
 */
public class MultiAgentSpecPublishable implements Publishable {

	private final MultiAgentSpec multiAgentSpec;

	private final LifecycleMetadata lifecycle;

	private final MultiAgentSpecWriter writer = new MultiAgentSpecWriter();

	private final LifecycleStamper stamper = new LifecycleStamper();

	private final SpecDiagramRefresh diagramRefresh = new SpecDiagramRefresh();

	public MultiAgentSpecPublishable(MultiAgentSpec multiAgentSpec, LifecycleMetadata lifecycle) {
		this.multiAgentSpec = multiAgentSpec;
		this.lifecycle = lifecycle;
	}

	@Override
	public String name() {
		return this.multiAgentSpec.process();
	}

	@Override
	public double baselinePassRate() {
		return this.lifecycle.baselinePassRate();
	}

	@Override
	public void writeTo(Path directory) throws IOException {
		this.writer.write(this.multiAgentSpec, directory);
		this.stamper.write(directory, this.lifecycle);
		this.diagramRefresh.multiAgentSpec(directory);
	}

}
