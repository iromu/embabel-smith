/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.improve;

import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Offline tests for the improve-text endpoint's guard rails: a missing model endpoint is
 * reported without calling the improver, blank text is refused, a successful revision
 * comes back under {@code improved}, and an improver failure is surfaced as an error
 * rather than a 5xx.
 */
@ExtendWith(MockitoExtension.class)
class ImproveTextControllerTest {

	@Mock
	ImproveTextService service;

	private static ModelEndpointConfig configured() {
		return new ModelEndpointConfig("http://localhost:4000", "key", "m1", "m1");
	}

	private static ModelEndpointConfig missing() {
		return new ModelEndpointConfig("", "", "", "");
	}

	@Test
	void withoutEndpointReportsModelNotConfigured() {
		ImproveTextController controller = new ImproveTextController(this.service, missing());

		ImproveTextResponse response = controller.improve(new ImproveTextRequest("text", "prompt", "m1"));

		assertThat(response.errorCode()).isEqualTo("MODEL_NOT_CONFIGURED");
		assertThat(response.improved()).isNull();
		verify(this.service, never()).improve(any(), any(), any());
	}

	@Test
	void blankTextIsRefused() {
		ImproveTextController controller = new ImproveTextController(this.service, configured());

		ImproveTextResponse response = controller.improve(new ImproveTextRequest("   ", "prompt", "m1"));

		assertThat(response.error()).contains("no text to improve");
		verify(this.service, never()).improve(any(), any(), any());
	}

	@Test
	void aSuccessfulRevisionComesBackUnderImproved() {
		when(this.service.improve(eq("the text"), eq("skill"), eq("m1"))).thenReturn("the improved text");
		ImproveTextController controller = new ImproveTextController(this.service, configured());

		ImproveTextResponse response = controller.improve(new ImproveTextRequest("the text", "skill", "m1"));

		assertThat(response.improved()).isEqualTo("the improved text");
		assertThat(response.error()).isNull();
	}

	@Test
	void anImproverFailureIsSurfacedAsAnError() {
		when(this.service.improve(any(), any(), any())).thenThrow(new RuntimeException("boom"));
		ImproveTextController controller = new ImproveTextController(this.service, configured());

		ImproveTextResponse response = controller.improve(new ImproveTextRequest("the text", "prompt", "m1"));

		assertThat(response.error()).contains("Improvement failed").contains("boom");
		assertThat(response.improved()).isNull();
	}

}
