/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.improve;

import org.iromu.embabel.smith.specformat.model.AgentSpec;

// Records the published candidate so the version the destination replaced stays addressable.
public interface CandidateStore {

	/**
	 * Records the candidate that was just published, at the version its artifact carries.
	 * @param candidate the published candidate pack
	 */
	void save(AgentSpec candidate);

}
