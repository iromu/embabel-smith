/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.hitl;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.embabel.ux.form.Button;
import com.embabel.ux.form.Control;
import com.embabel.ux.form.Form;
import com.embabel.ux.form.FormSubmission;
import com.embabel.ux.form.TextField;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The surface leg at the data level: the form flow's wire shape bridges the awaitable's
 * Form and the submission that resumes the run — one field per declared property, the
 * submit event carrying each field's data-model path, resolving to the values map the
 * resumed awaitable consumes under the rendered form's id. The outbound leg exists in the
 * product; the inbound submit→resume leg does not — this is the mapping contract wave 4's
 * surface work implements.
 *
 * @author Ivan Rodriguez
 */
class FormFlowRoundTripTest {

	@Test
	void theFormFlowsWireShapeCarriesTheTypeAndTheSubmissionComesBackAsTheCarrier() {
		DynamicFormAwaitable awaitable = new DynamicFormAwaitable(HitlPocAgent.setpointType(), HitlPocAgent.BINDING,
				"Approve the setpoints");
		Form form = awaitable.getPayload();

		List<String> bindings = form.getControls()
			.stream()
			.filter((Control control) -> control instanceof TextField)
			.map(Control::getId)
			.toList();
		assertThat(bindings).containsExactly("targetTemperature", "mode");
		assertThat(form.getControls()).anyMatch((Control control) -> control instanceof Button);

		Map<String, Object> submitContext = new LinkedHashMap<>();
		for (String binding : bindings) {
			submitContext.put(binding, Map.of("@path", "/form/" + binding));
		}

		Map<String, Object> dataModel = Map.of("form", Map.of("targetTemperature", "88.5", "mode", "cooling"));
		Map<String, Object> values = resolveContext(submitContext, dataModel);
		assertThat(values).containsEntry("targetTemperature", "88.5").containsEntry("mode", "cooling");

		FormSubmission submission = new FormSubmission(form.getId(), values, UUID.randomUUID().toString(),
				Instant.now());
		assertThat(submission.getFormId()).isEqualTo(form.getId());
		assertThat(submission.getValues()).isEqualTo(values);
	}

	// The surface's @path resolution — the contract the inbound leg implements: each
	// event-context entry is {@path: /form/<binding>}; resolving it against the data
	// model yields the submission's values map.
	private static Map<String, Object> resolveContext(Map<String, Object> context, Map<String, Object> dataModel) {
		Map<String, Object> values = new LinkedHashMap<>();
		context.forEach((field, reference) -> {
			String path = String.valueOf(((Map<?, ?>) reference).get("@path"));
			Object current = dataModel;
			for (String segment : path.substring(1).split("/")) {
				current = ((Map<?, ?>) current).get(segment);
			}
			values.put(field, current);
		});
		return values;
	}

}
