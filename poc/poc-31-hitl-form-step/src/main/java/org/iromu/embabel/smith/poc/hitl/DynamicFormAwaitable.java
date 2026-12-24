/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.hitl;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.DomainInstanceKt;
import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.PropertyDefinition;
import com.embabel.agent.core.ValuePropertyDefinition;
import com.embabel.agent.core.hitl.AbstractAwaitable;
import com.embabel.agent.core.hitl.FormResponse;
import com.embabel.agent.core.hitl.ResponseImpact;
import com.embabel.ux.form.Button;
import com.embabel.ux.form.Checkbox;
import com.embabel.ux.form.Control;
import com.embabel.ux.form.DefaultFormProcessor;
import com.embabel.ux.form.Form;
import com.embabel.ux.form.FormSubmission;
import com.embabel.ux.form.FormSubmissionResult;
import com.embabel.ux.form.TextField;

/**
 * A form awaitable over a declared dynamic output type — the shape a form step emits onto
 * the hitl layer once page 05 scope C lands. The platform's own form pipeline
 * (WaitFor.formSubmission, FormBindingRequest, SimpleFormGenerator) is Class-based at
 * every seam; this one takes the DomainType the spec declares, renders a control per
 * declared property, and binds the submission as a _typeName-tagged map — the carrier
 * satisfiesType accepts for a dynamic type — so no Class ever exists.
 *
 * @author Ivan Rodriguez
 */
public class DynamicFormAwaitable extends AbstractAwaitable<Form, FormResponse> {

	private final DomainType type;

	private final String bindingName;

	public DynamicFormAwaitable(DomainType type, String bindingName, String title) {
		this(type, bindingName, title, UUID.randomUUID().toString(), Instant.now());
	}

	private DynamicFormAwaitable(DomainType type, String bindingName, String title, String id, Instant timestamp) {
		super(buildForm(type, title), id, timestamp, true);
		this.type = type;
		this.bindingName = bindingName;
	}

	/**
	 * Rebuild an awaitable exactly as it was checkpointed. Control ids are the property
	 * names, so the rendered controls survive a round-trip byte-identical; only the
	 * container ids (form, submit button) regenerate.
	 */
	public static DynamicFormAwaitable restore(DomainType type, String bindingName, String title, String id,
			Instant timestamp) {
		return new DynamicFormAwaitable(type, bindingName, title, id, timestamp);
	}

	public DomainType getType() {
		return this.type;
	}

	public String getBindingName() {
		return this.bindingName;
	}

	@Override
	public ResponseImpact onResponse(FormResponse response, AgentProcess agentProcess) {
		FormSubmission submission = response.getFormSubmission();
		FormSubmissionResult result = new DefaultFormProcessor().processSubmission(this.getPayload(), submission);
		if (!result.getValid()) {
			throw new IllegalStateException("Form submission is invalid: " + result.getValidationErrors());
		}
		Map<String, Object> carrier = taggedMap(submission.getValues());
		// The same two calls FormBindingRequest.bind makes on resume: the named binding
		// satisfies the goal's data-binding condition, the added object is the run's
		// output. addObject, not plusAssign: from Java the carrier's Map type resolves
		// plusAssign to the bindAll overload, which spreads the carrier's entries into
		// individual bindings instead of adding it as one object.
		agentProcess.set(this.bindingName, carrier);
		agentProcess.addObject(carrier);
		return ResponseImpact.UPDATED;
	}

	static Form buildForm(DomainType type, String title) {
		List<Control> controls = new ArrayList<>();
		for (PropertyDefinition property : type.getProperties()) {
			controls.add(controlFor(property));
		}
		controls.add(new Button("Submit", "Submit", UUID.randomUUID().toString()));
		return new Form(title, controls, UUID.randomUUID().toString());
	}

	private static Control controlFor(PropertyDefinition property) {
		String name = property.getName();
		String label = labelFor(name);
		if ((property instanceof ValuePropertyDefinition value) && "boolean".equals(value.getType())) {
			return new Checkbox(label, false, true, false, name);
		}
		return new TextField(label, "Enter " + label.toLowerCase(Locale.ROOT), "", null, true, false, null, null, name);
	}

	// SimpleFormGenerator's label rule: split camelCase, sentence-case the first word.
	private static String labelFor(String name) {
		StringBuilder label = new StringBuilder();
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			if ((i > 0) && Character.isUpperCase(c)) {
				label.append(' ');
			}
			label.append((i == 0) ? Character.toUpperCase(c) : c);
		}
		return label.toString();
	}

	private Map<String, Object> taggedMap(Map<String, Object> values) {
		Map<String, Object> carrier = new LinkedHashMap<>();
		carrier.put(DomainInstanceKt.TYPE_NAME_KEY, this.type.getName());
		carrier.put(DomainInstanceKt.TYPE_LABELS_KEY, List.of(this.type.getName()));
		for (PropertyDefinition property : this.type.getProperties()) {
			Object raw = values.get(property.getName());
			if (raw != null) {
				carrier.put(property.getName(), coerce(raw, property));
			}
		}
		return carrier;
	}

	private static Object coerce(Object raw, PropertyDefinition property) {
		if (property instanceof ValuePropertyDefinition value) {
			String text = String.valueOf(raw);
			return switch (value.getType()) {
				case "number", "double", "float" -> Double.parseDouble(text);
				case "integer", "int", "long" -> Long.parseLong(text);
				case "boolean" -> (raw instanceof Boolean bool) ? bool : Boolean.parseBoolean(text);
				default -> text;
			};
		}
		return raw;
	}

}
