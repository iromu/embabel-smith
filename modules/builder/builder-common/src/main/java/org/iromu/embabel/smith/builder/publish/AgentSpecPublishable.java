/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.publish;

import java.io.IOException;
import java.nio.file.Path;

import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleStamper;
import org.iromu.embabel.smith.builder.specdiagram.SpecDiagramReadme;
import org.iromu.embabel.smith.builder.specdiagram.SpecDiagramRenderer;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.AgentSpec;

/**
 * The agent-spec spec as a {@link Publishable}: the spec directory (manifest, goal,
 * steps, types) plus its {@code lifecycle.yml} sidecar, written by the shared
 * {@link AgentSpecWriter} and {@link LifecycleStamper}.
 *
 * @author Ivan Rodriguez
 */
public class AgentSpecPublishable implements Publishable {

	private final AgentSpec spec;

	private final LifecycleMetadata lifecycle;

	private final AgentSpecWriter writer = new AgentSpecWriter();

	private final LifecycleStamper stamper = new LifecycleStamper();

	private final SpecDiagramRenderer diagramRenderer = new SpecDiagramRenderer();

	public AgentSpecPublishable(AgentSpec spec, LifecycleMetadata lifecycle) {
		this.spec = spec;
		this.lifecycle = lifecycle;
	}

	@Override
	public String name() {
		return this.spec.name();
	}

	@Override
	public double baselinePassRate() {
		return this.lifecycle.baselinePassRate();
	}

	@Override
	public void writeTo(Path directory) throws IOException {
		this.writer.write(this.spec, directory);
		this.stamper.write(directory, this.lifecycle);
		SpecDiagramReadme.refreshOrCreate(directory, this.spec.name(), this.diagramRenderer.render(this.spec));
	}

}
