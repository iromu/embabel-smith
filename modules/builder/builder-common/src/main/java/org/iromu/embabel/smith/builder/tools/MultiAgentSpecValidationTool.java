/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import com.embabel.agent.api.annotation.LlmTool;
import org.iromu.embabel.smith.builder.core.AgentSpecNormalizer;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidationResult;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidator;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class MultiAgentSpecValidationTool {

	private static final ObjectMapper JSON = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	private final MultiAgentSpecValidator validator = new MultiAgentSpecValidator();

	/**
	 * Validates the process the drafting step is about to return, reporting exactly what
	 * the validator reported.
	 * @param processJson the process as a JSON document — its manifest and its agents, in
	 * run order; markdown fences and prose around it are tolerated, as every generator's
	 * parse tolerates them
	 * @return the validator's own result, unchanged: its findings, shared-type count,
	 * connectivity and cycle
	 */
	@LlmTool(description = "Validate a multi-agent process and report its findings: agents that export the same goal, "
			+ "step inputs no agent produces, goals unreachable from the entry, and cycles between agents. The argument "
			+ "is the process document you are about to return, not a path to a process on disk. Returns nothing when "
			+ "the process is sound.")
	public MultiAgentSpecValidationResult validateProcess(String processJson) {
		return this.validator.validate(read(processJson));
	}

	/**
	 * The document as the aggregate the service consumes.
	 * @param processJson the process as JSON text
	 * @return the process
	 * @throws IllegalArgumentException when the text is not a process document, which is
	 * the same named failure the directory reader raised for a directory it could not
	 * read
	 */
	static MultiAgentSpec read(String processJson) {
		try {
			return JSON.readValue(AgentSpecNormalizer.extractJson(processJson), MultiAgentSpec.class);
		}
		catch (Exception ex) {
			throw new IllegalArgumentException("Failed to read the process document: " + ex.getMessage(), ex);
		}
	}

}
