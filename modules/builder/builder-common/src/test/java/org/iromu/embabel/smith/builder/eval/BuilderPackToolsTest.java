/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import com.embabel.agent.api.annotation.LlmTool;
import com.embabel.agent.api.tool.Tool;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.builder.tools.AgentSpecValidationTool;
import org.iromu.embabel.smith.builder.tools.ToolSurface;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BuilderPackToolsTest {

	// The wire name is spelled literally so the assertion pins the string the model is
	// offered, not whatever the production constant says.
	private static final String SPEC_JSON = "specJson";

	private static final String DANGLING = "DANGLING_TYPE_REF";

	@Test
	void theSchemaNamesTheArgumentAfterTheAdaptersSignatureRatherThanJavacsPlaceholder() {
		Tool tool = BuilderPackTools.validationTool(new ToolSurface());
		List<Tool.Parameter> parameters = tool.getDefinition().getInputSchema().getParameters();

		assertThat(parameters).as("the validator takes one argument").hasSize(1);
		assertThat(parameters.get(0).getName()).as("the name the model is given, which is also the key the call binds")
			.isEqualTo(SPEC_JSON);
		assertThat(tool.getDefinition().getInputSchema().toJsonSchema()).contains(SPEC_JSON).doesNotContain("arg0");
	}

	@Test
	void theToolBodyCallsTheValidatorAndReportsExactlyWhatItFound() throws JsonProcessingException {
		String wellFormed = BuilderPackTools.findings(wrapped(specJson("com.embabel.chat.AssistantMessage")));
		String broken = BuilderPackTools.findings(wrapped(specJson("NoSuchType")));

		// The pass is the validator's silence, the failure is its finding verbatim —
		// code, message and the step file it names — so nothing was added between the
		// tool and the service.
		assertThat(wellFormed).as("findings for a sound spec").startsWith("No findings");
		assertThat(broken).as("findings for a draft with an undeclared output type")
			.contains("neither framework-provided nor declared")
			.contains("steps/say.yml");
	}

	@Test
	void aSpecCarriedAsTheArgumentIsCheckedAsASpecRatherThanAsADirectoryOnDisk() throws JsonProcessingException {
		String findings = BuilderPackTools.findings(wrapped(specJson("NoSuchType")));

		assertThat(findings).as("findings for a draft whose step outputs an undeclared type")
			.contains(DANGLING)
			.doesNotContain("LAYOUT_MISSING_MANIFEST");
	}

	/**
	 * The same spec with no wrapper key naming it, which is what a model sends when it
	 * treats the argument list as the answer. The raw text is a spec, so it is passed
	 * through rather than discarded as a call that carried no argument.
	 */
	@Test
	void aCallThatSentTheSpecAsTheWholeArgumentIsCheckedToo() {
		assertThat(BuilderPackTools.findings(specJson("NoSuchType"))).contains(DANGLING)
			.doesNotContain("LAYOUT_MISSING_MANIFEST");
	}

	private static String wrapped(String spec) throws JsonProcessingException {
		return new ObjectMapper().writeValueAsString(Map.of(SPEC_JSON, spec));
	}

	private static String specJson(String stepOutputType) {
		return specJson(stepOutputType, true);
	}

	private static String specJson(String stepOutputType, boolean exported) {
		return """
				{"manifest": {"name": "probe", "version": "1.0.0"},
				 "goal": {"stepType": "goal", "name": "done", "description": "A drafted spec",
				          "outputTypeName": "com.embabel.chat.AssistantMessage", "export": %s},
				 "steps": [{"stepType": "action", "name": "say", "description": "Say the input back",
				             "inputTypeNames": ["com.embabel.agent.domain.io.UserInput"],
				             "outputTypeName": "%s",
				             "prompt": "Repeat: {{userInput.content}}"}]}
				""".formatted(exported, stepOutputType);
	}

	@Test
	void aDraftWhoseOnlyDefectTheBuildPatchesIsNotHandedBackAsHomework() throws JsonProcessingException {
		String findings = BuilderPackTools.findings(wrapped(specJson("com.embabel.chat.AssistantMessage", false)));

		assertThat(findings).as("nothing to edit").contains("No findings you need to fix");
		assertThat(findings).as("the goal finding is still named, as the build's own fix")
			.contains("GOAL_NOT_EXPORTED")
			.contains("normalizer");
	}

	/**
	 * The same draft with a defect no normalizer touches. The type finding keeps its line
	 * and its place ahead of the build-patched note, so the second half cannot excuse the
	 * first.
	 */
	@Test
	void aFindingTheBuildCannotFixKeepsItsLineBesideTheNoteAboutTheOnesItCan() throws JsonProcessingException {
		String findings = BuilderPackTools.findings(wrapped(specJson("NoSuchType", false)));

		assertThat(findings).contains(DANGLING).contains("GOAL_NOT_EXPORTED").contains("normalizer");
		assertThat(findings.indexOf(DANGLING)).as("the finding the model must fix comes first")
			.isLessThan(findings.indexOf("normalizer"));
	}

	@Test
	void aCallThatNamedNoSpecIsAnsweredRatherThanThrown() {
		assertThat(BuilderPackTools.findings("{}")).contains(SPEC_JSON);
		assertThat(BuilderPackTools.findings(null)).contains(SPEC_JSON);

		// The call the old tool answered with a layout finding. A path is not a spec, so
		// it is now the validator's parse finding instead — still a finding, and one that
		// says what is wrong with the argument rather than with a directory.
		assertThat(BuilderPackTools.findings("\"specs/builder-single-spec\"")).contains("PARSE_ERROR");
	}

	// Read reflectively so the tool cannot drift from the adapter class whose behaviour
	// it has.
	@Test
	void theToolDescribesTheAdapterAsItsAnnotationDoes() throws ReflectiveOperationException {
		Method method = AgentSpecValidationTool.class.getDeclaredMethod("validatePack", String.class);
		LlmTool annotation = method.getAnnotation(LlmTool.class);

		assertThat(annotation).as("the adapter still carries @LlmTool").isNotNull();
		assertThat(BuilderPackTools.VALIDATE_PACK).as("a blank @LlmTool name means the method's own name")
			.isEqualTo(annotation.name().isEmpty() ? method.getName() : annotation.name());
		assertThat(BuilderPackTools.validationTool(new ToolSurface()).getDefinition().getDescription())
			.as("description the model reads for %s", BuilderPackTools.VALIDATE_PACK)
			.isEqualTo(annotation.description());
	}

	// This module compiles without -parameters, so a reflection-derived tool would
	// publish javac's placeholder arg name as the key the call reads back.
	@Test
	void fromTheAnnotationYieldsAToolWhoseArgumentReflectionNamesWithoutParameters() {
		List<Tool> reflected = Tool.fromInstance(new AgentSpecValidationTool());

		assertThat(reflected).as("fromInstance found the @LlmTool method").hasSize(1);
		List<Tool.Parameter> parameters = reflected.get(0).getDefinition().getInputSchema().getParameters();
		assertThat(parameters).as("one argument, as the adapter declares").hasSize(1);
		assertThat(parameters.get(0).getName())
			.as("the name javac emitted: no pom in this repository passes -parameters")
			.isNotEqualTo(SPEC_JSON);
	}

}
