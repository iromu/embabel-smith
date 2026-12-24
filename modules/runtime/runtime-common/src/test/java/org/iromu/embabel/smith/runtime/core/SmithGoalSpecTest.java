/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.core.Goal;
import com.embabel.agent.core.JvmType;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.agent.spec.model.BackgroundMessage;
import com.embabel.agent.spec.model.GoalSpec;
import com.embabel.agent.spec.model.StepSpec;
import com.embabel.agent.spec.model.StepSpecContext;
import com.embabel.agent.spec.yml.YmlStepSpecRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class SmithGoalSpecTest {

	private static final String USER_INPUT = "com.embabel.agent.domain.io.UserInput";

	private static final String BACKGROUND_MESSAGE = "com.embabel.agent.spec.model.BackgroundMessage";

	@Test
	void emitCarriesTheDeclaredExportOntoTheGoal() {
		SmithGoalSpec spec = new SmithGoalSpec("performResearch", "The research is done", BACKGROUND_MESSAGE, true,
				true, "researchTool", List.of(USER_INPUT));

		Goal goal = spec.emit(context());

		assertThat(goal.getExport().getName()).isEqualTo("researchTool");
		assertThat(goal.getExport().getRemote()).isTrue();
		assertThat(goal.getExport().getLocal()).isTrue();
		assertThat(goal.getExport().getStartingInputTypes()).contains(UserInput.class);
	}

	@Test
	void declaredStartingTypesStayOutOfTheGoalInputBinding() {
		// The platform turns every input binding into a goal precondition, so a declared
		// starting type bound there would make the plan require it at the goal's end;
		// the input binding stays the output-derived entry instead.
		SmithGoalSpec spec = new SmithGoalSpec("performResearch", "The research is done", BACKGROUND_MESSAGE, true,
				null, null, List.of("ResearchSubject", USER_INPUT));

		Goal goal = spec.emit(context());

		assertThat(goal.getInputs()).hasSize(1);
		assertThat(String.valueOf(goal.getInputs())).contains("backgroundMessage");
		assertThat(String.valueOf(goal.getInputs())).doesNotContain("researchSubject");
	}

	@Test
	void aGoalDeclaringOnlyTheUserInputEntryEmitsWhatUpstreamsGoalSpecEmits() {
		StepSpecContext context = context();
		Goal upstream = new GoalSpec("briefDone", "The brief is done", BACKGROUND_MESSAGE, true, "goal").emit(context);
		Goal smith = new SmithGoalSpec("briefDone", "The brief is done", BACKGROUND_MESSAGE, true, null, null,
				List.of(USER_INPUT))
			.emit(context);

		assertEmittedTheSameExceptValue(upstream, smith);
	}

	@Test
	void aGoalCarryingNoDeclarationEmitsWhatUpstreamsGoalSpecEmits() {
		StepSpecContext context = context();
		Goal upstream = new GoalSpec("briefDone", "The brief is done", BACKGROUND_MESSAGE, true, "goal").emit(context);
		Goal smith = new SmithGoalSpec("briefDone", "The brief is done", BACKGROUND_MESSAGE, true, null, null, null)
			.emit(context);

		assertEmittedTheSameExceptValue(upstream, smith);
	}

	// The comparison is field-by-field rather than on the goal itself: the value
	// function's default is a distinct lambda instance per emit, and a data class
	// compares it by reference.
	private static void assertEmittedTheSameExceptValue(Goal upstream, Goal smith) {
		assertThat(smith.getName()).isEqualTo(upstream.getName());
		assertThat(smith.getDescription()).isEqualTo(upstream.getDescription());
		assertThat(smith.getPre()).isEqualTo(upstream.getPre());
		assertThat(smith.getInputs()).isEqualTo(upstream.getInputs());
		assertThat(smith.getOutputType()).isEqualTo(upstream.getOutputType());
		assertThat(smith.getTags()).isEqualTo(upstream.getTags());
		assertThat(smith.getExamples()).isEqualTo(upstream.getExamples());
		assertThat(smith.getExport()).isEqualTo(upstream.getExport());
		assertThat(smith.getValue()).isNotNull();
	}

	@Test
	void deserializesFromTheYamlTheAssemblerStages(@TempDir Path dir) throws IOException {
		Files.writeString(dir.resolve("goal-0.yml"), """
				stepType: org.iromu.embabel.smith.runtime.core.SmithGoalSpec
				name: performResearch
				description: "The research is done"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				remote: true
				exportName: researchTool
				startingInputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				""");

		List<StepSpec<?>> found = new ArrayList<>();
		new YmlStepSpecRepository(dir.toString(), List.of(SmithGoalSpec.class)).findAll().forEach(found::add);

		assertThat(found).singleElement().isInstanceOf(SmithGoalSpec.class);
		SmithGoalSpec spec = (SmithGoalSpec) found.get(0);
		assertThat(spec.name()).isEqualTo("performResearch");
		assertThat(spec.outputTypeName()).isEqualTo(BACKGROUND_MESSAGE);
		assertThat(spec.export()).isTrue();
		assertThat(spec.remote()).isTrue();
		assertThat(spec.exportName()).isEqualTo("researchTool");
		assertThat(spec.startingInputTypeNames()).containsExactly(USER_INPUT);
	}

	private static StepSpecContext context() {
		DataDictionary dictionary = DataDictionary.fromDomainTypes("test",
				List.of(new JvmType(UserInput.class), new JvmType(BackgroundMessage.class)));
		return new StepSpecContext("test", dictionary, List.of(), List.of(), List.of());
	}

}
