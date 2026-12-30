/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.DomainInstanceKt;
import com.embabel.agent.core.DynamicType;
import com.embabel.agent.core.ValuePropertyDefinition;
import com.embabel.agent.core.hitl.FormResponse;
import com.embabel.agent.core.hitl.ResponseImpact;
import com.embabel.ux.form.Control;
import com.embabel.ux.form.Form;
import com.embabel.ux.form.FormSubmission;
import com.embabel.ux.form.TextField;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * BH-15's gate: a malformed numeric submission is refused with a field-named validation
 * failure and never reaches the process, valid numerics still coerce, and the resume path
 * refuses the submission without running the process.
 */
class FormAwaitableNumericValidationTest {

	@Test
	void aMalformedValueForAnyNumericTypeFailsOnTheFieldAndNeverTouchesTheProcess() {
		for (String numericType : List.of("number", "double", "float", "integer", "int", "long")) {
			FormAwaitable awaitable = awaitableWith(numericType, "count");
			AgentProcess process = mock(AgentProcess.class);

			Throwable thrown = catchThrowable(
					() -> awaitable.onResponse(response(awaitable, Map.of("count", "not-a-number")), process));

			assertThat(thrown).as("numeric type %s", numericType)
				.isInstanceOf(FormAwaitable.FormValidationException.class)
				.isNotInstanceOf(NumberFormatException.class);
			assertThat(((FormAwaitable.FormValidationException) thrown).fieldErrors()).containsKey("count");
			verify(process, never()).set(any(), any());
			verify(process, never()).addObject(any());
		}
	}

	@Test
	void anOverflowingWholeNumberFailsOnTheFieldNotTheParser() {
		// The whole-number pattern admits any digit run, so the coercion is the last
		// gate.
		FormAwaitable awaitable = awaitableWith("long", "count");
		AgentProcess process = mock(AgentProcess.class);

		Throwable thrown = catchThrowable(
				() -> awaitable.onResponse(response(awaitable, Map.of("count", "99999999999999999999")), process));

		assertThat(thrown).isInstanceOf(FormAwaitable.FormValidationException.class)
			.isNotInstanceOf(NumberFormatException.class);
		assertThat(((FormAwaitable.FormValidationException) thrown).fieldErrors()).containsKey("count");
		verify(process, never()).set(any(), any());
		verify(process, never()).addObject(any());
	}

	@Test
	void aValidDecimalValueCoercesAndBinds() {
		FormAwaitable awaitable = awaitableWith("number", "targetTemperature");
		AgentProcess process = mock(AgentProcess.class);

		ResponseImpact impact = awaitable.onResponse(response(awaitable, Map.of("targetTemperature", "88.5")), process);

		assertThat(impact).isEqualTo(ResponseImpact.UPDATED);
		Map<String, Object> carrier = boundCarrier(process);
		assertThat(carrier).containsEntry("targetTemperature", 88.5d);
		assertThat(carrier).containsEntry(DomainInstanceKt.TYPE_NAME_KEY, "NumericForm");
	}

	@Test
	void aValidWholeNumberCoercesToALongAndBinds() {
		FormAwaitable awaitable = awaitableWith("integer", "count");
		AgentProcess process = mock(AgentProcess.class);

		ResponseImpact impact = awaitable.onResponse(response(awaitable, Map.of("count", "42")), process);

		assertThat(impact).isEqualTo(ResponseImpact.UPDATED);
		assertThat(boundCarrier(process)).containsEntry("count", 42L);
	}

	@Test
	void numericControlsCarryTheValidationPatternAndTextControlsDoNot() {
		DynamicType type = new DynamicType("NumericForm", "A form with numeric and text properties",
				List.of(new ValuePropertyDefinition("count", "integer"), new ValuePropertyDefinition("ratio", "number"),
						new ValuePropertyDefinition("mode", "string")),
				List.of(), true);
		Form form = new FormAwaitable(type, "output", "Enter the values").getPayload();

		TextField count = (TextField) control(form, "count");
		assertThat(count.getValidationPattern()).isNotNull();
		assertThat(Pattern.matches(count.getValidationPattern(), "42")).isTrue();
		assertThat(Pattern.matches(count.getValidationPattern(), "not-a-number")).isFalse();
		assertThat(count.getValidationMessage()).contains("Count");

		TextField ratio = (TextField) control(form, "ratio");
		assertThat(ratio.getValidationPattern()).isNotNull();
		assertThat(Pattern.matches(ratio.getValidationPattern(), "88.5")).isTrue();
		assertThat(Pattern.matches(ratio.getValidationPattern(), "not-a-number")).isFalse();
		assertThat(ratio.getValidationMessage()).contains("Ratio");

		assertThat(((TextField) control(form, "mode")).getValidationPattern()).isNull();
	}

	@Test
	void theResumePathRefusesMalformedInputWithoutRunningTheProcess() {
		RuntimeCore core = new RuntimeCore(mock(AgentPlatform.class));
		AgentProcess process = mock(AgentProcess.class);
		when(process.lastResult()).thenReturn(awaitableWith("integer", "count"));

		assertThatExceptionOfType(FormAwaitable.FormValidationException.class)
			.isThrownBy(() -> core.resume(process, Map.of("count", "not-a-number")));

		verify(process, never()).run();
		verify(process, never()).set(any(), any());
		verify(process, never()).addObject(any());
	}

	private static FormAwaitable awaitableWith(String propertyType, String propertyName) {
		DynamicType type = new DynamicType("NumericForm", "A form with one numeric property",
				List.of(new ValuePropertyDefinition(propertyName, propertyType)), List.of(), true);
		return new FormAwaitable(type, "output", "Enter the value");
	}

	private static FormResponse response(FormAwaitable awaitable, Map<String, Object> values) {
		FormSubmission submission = new FormSubmission(awaitable.getPayload().getId(), new LinkedHashMap<>(values),
				UUID.randomUUID().toString(), Instant.now());
		return new FormResponse(UUID.randomUUID().toString(), awaitable.getId(), submission, false, Instant.now());
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> boundCarrier(AgentProcess process) {
		ArgumentCaptor<Map> bound = ArgumentCaptor.forClass(Map.class);
		verify(process).set(eq("output"), bound.capture());
		return bound.getValue();
	}

	private static Control control(Form form, String id) {
		return form.getControls()
			.stream()
			.filter((candidate) -> candidate.getId().equals(id))
			.findFirst()
			.orElseThrow();
	}

}
