/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.nlcompile;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.spec.compile.AgentCompilationResult;
import com.embabel.agent.spec.compile.DefaultNaturalLanguageCompiler;
import com.embabel.agent.spec.model.StepSpecContext;
import com.embabel.common.ai.model.LlmOptions;

/**
 * De-risks the NL-to-draft path (POC 2): turns a plain-language description into an
 * AgentCompilationResult.
 *
 * @author Ivan Rodriguez
 */
public class NlCompileRunner {

	private final DefaultNaturalLanguageCompiler compiler;

	private final StepSpecContextFactory contextFactory;

	private final DataDictionary dataDictionary;

	public NlCompileRunner(Ai ai, DataDictionary dataDictionary, LlmOptions llmOptions) {
		this.compiler = new DefaultNaturalLanguageCompiler(ai, llmOptions);
		this.contextFactory = new StepSpecContextFactory();
		this.dataDictionary = dataDictionary;
	}

	public AgentCompilationResult compile(String agentName, String description) {
		StepSpecContext context = this.contextFactory.forAgent(agentName, this.dataDictionary);
		return this.compiler.compileAgent(agentName, description, context);
	}

}
