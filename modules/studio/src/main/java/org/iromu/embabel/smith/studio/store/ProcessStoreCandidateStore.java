/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import org.iromu.embabel.smith.builder.improve.CandidateStore;
import org.iromu.embabel.smith.specformat.model.AgentSpec;

public class ProcessStoreCandidateStore implements CandidateStore {

	private final ProcessStore store;

	public ProcessStoreCandidateStore(ProcessStore store) {
		this.store = store;
	}

	@Override
	public void save(AgentSpec candidate) {
		this.store.saveAgentSpecWhenConfigured(candidate);
	}

}
