/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.spec.compile.AgentCompilationResult;

public interface AgentSpecCompiler {

	AgentCompilationResult compile(String agentName, String description, DataDictionary dataDictionary);

	// The default ignores the model, so an offline fake that answers for the configured
	// model keeps working.
	default AgentCompilationResult compile(String agentName, String description, DataDictionary dataDictionary,
			String model) {
		return compile(agentName, description, dataDictionary);
	}

}
