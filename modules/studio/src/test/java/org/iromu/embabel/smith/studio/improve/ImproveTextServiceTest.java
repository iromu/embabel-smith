/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.improve;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.api.common.PromptRunner;
import com.embabel.common.ai.model.LlmOptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Offline tests for the on-demand improver: the chosen model is pinned onto the call, an
 * empty answer falls back to the input rather than clearing the editor, and an unknown
 * kind is refused before any model call.
 */
@ExtendWith(MockitoExtension.class)
class ImproveTextServiceTest {

	@Mock
	Ai ai;

	@Mock
	PromptRunner runner;

	@BeforeEach
	void setUp() {
		lenient().when(this.ai.withLlm(any(LlmOptions.class))).thenReturn(this.runner);
		lenient().when(this.runner.withSystemPrompt(anyString())).thenReturn(this.runner);
	}

	@Test
	void pinsTheChosenModelOntoTheCall() {
		when(this.runner.generateText(anyString())).thenReturn("a sharper prompt");
		ImproveTextService service = new ImproveTextService(this.ai);

		String improved = service.improve("a vague prompt", "prompt", "gpt-test");

		assertThat(improved).isEqualTo("a sharper prompt");
		verify(this.ai).withLlm(argThat((LlmOptions options) -> "gpt-test".equals(options.getModel())));
	}

	@Test
	void trimsTheAnswer() {
		when(this.runner.generateText(anyString())).thenReturn("  a sharper prompt  \n");
		ImproveTextService service = new ImproveTextService(this.ai);

		assertThat(service.improve("a vague prompt", "prompt", null)).isEqualTo("a sharper prompt");
	}

	@Test
	void anEmptyAnswerFallsBackToTheInput() {
		when(this.runner.generateText(anyString())).thenReturn("   ");
		ImproveTextService service = new ImproveTextService(this.ai);

		assertThat(service.improve("the original", "skill", null)).isEqualTo("the original");
	}

	@Test
	void anUnknownKindIsRefusedBeforeAnyModelCall() {
		ImproveTextService service = new ImproveTextService(this.ai);

		assertThatThrownBy(() -> service.improve("text", "nonsense", null)).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("Unknown improve kind 'nonsense'");
		verify(this.ai, never()).withLlm(any(LlmOptions.class));
	}

}
