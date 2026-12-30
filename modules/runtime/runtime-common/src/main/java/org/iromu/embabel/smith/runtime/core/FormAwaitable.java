/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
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
 * The form awaitable a form step parks the run on: one control per declared property of
 * the step's output type, the submission bound as a _typeName-tagged map — the carrier
 * satisfiesType accepts for a dynamic type, so no Class ever exists behind the form.
 *
 * @author Ivan Rodriguez
 */
public class FormAwaitable extends AbstractAwaitable<Form, FormResponse> {

	// The numeric property types the form coerces to a JVM number, and the full-match
	// pattern each control carries so malformed text fails validation before the parse.
	private static final String DECIMAL_PATTERN = "[-+]?([0-9]+(\\.[0-9]*)?|\\.[0-9]+)";

	private static final String WHOLE_PATTERN = "[-+]?[0-9]+";

	private final DomainType type;

	private final String bindingName;

	public FormAwaitable(DomainType type, String bindingName, String title) {
		this(type, bindingName, title, UUID.randomUUID().toString(), Instant.now());
	}

	private FormAwaitable(DomainType type, String bindingName, String title, String id, Instant timestamp) {
		super(buildForm(type, title), id, timestamp, true);
		this.type = type;
		this.bindingName = bindingName;
	}

	/**
	 * Rebuild an awaitable exactly as it was checkpointed. Control ids are the property
	 * names, so the rendered controls survive a round-trip byte-identical; only the
	 * container ids (form, submit button) regenerate.
	 */
	public static FormAwaitable restore(DomainType type, String bindingName, String title, String id,
			Instant timestamp) {
		return new FormAwaitable(type, bindingName, title, id, timestamp);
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
			throw new FormValidationException(result.getValidationErrors());
		}
		Map<String, String> conversionErrors = new LinkedHashMap<>();
		Map<String, Object> carrier = taggedMap(submission.getValues(), conversionErrors);
		if (!conversionErrors.isEmpty()) {
			throw new FormValidationException(conversionErrors);
		}
		// The same two calls FormBindingRequest.bind makes on resume: the named binding
		// satisfies the goal's data-binding condition, the added object is the run's
		// output. addObject, not plusAssign: from Java the carrier's Map type resolves
		// plusAssign to the bindAll overload, which spreads the carrier's entries into
		// individual bindings instead of adding it as one object. Both happen only after
		// the submission validates, so an invalid submission never reaches the process.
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
		String placeholder = "Enter " + label.toLowerCase(Locale.ROOT);
		if (property instanceof ValuePropertyDefinition value) {
			String type = value.getType();
			if ("boolean".equals(type)) {
				return new Checkbox(label, false, true, false, name);
			}
			if (isDecimal(type) || isWhole(type)) {
				return new TextField(label, placeholder, "", null, true, false,
						isDecimal(type) ? DECIMAL_PATTERN : WHOLE_PATTERN, numberMessage(property), name);
			}
		}
		return new TextField(label, placeholder, "", null, true, false, null, null, name);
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

	private Map<String, Object> taggedMap(Map<String, Object> values, Map<String, String> conversionErrors) {
		Map<String, Object> carrier = new LinkedHashMap<>();
		carrier.put(DomainInstanceKt.TYPE_NAME_KEY, this.type.getName());
		carrier.put(DomainInstanceKt.TYPE_LABELS_KEY, List.of(this.type.getName()));
		for (PropertyDefinition property : this.type.getProperties()) {
			Object raw = values.get(property.getName());
			if (raw != null) {
				try {
					carrier.put(property.getName(), coerce(raw, property));
				}
				catch (NumberFormatException ex) {
					// A pattern that let a numeric text through — an overflowing whole
					// number, say: name the field instead of leaking the parse error.
					conversionErrors.put(property.getName(), numberMessage(property));
				}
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

	private static boolean isDecimal(String type) {
		return "number".equals(type) || "double".equals(type) || "float".equals(type);
	}

	private static boolean isWhole(String type) {
		return "integer".equals(type) || "int".equals(type) || "long".equals(type);
	}

	private static String numberMessage(PropertyDefinition property) {
		String label = labelFor(property.getName());
		String type = (property instanceof ValuePropertyDefinition value) ? value.getType() : "";
		if (isDecimal(type)) {
			return label + " must be a decimal number";
		}
		if (isWhole(type)) {
			return label + " must be a whole number";
		}
		return label + " must be a valid number";
	}

	/**
	 * A submission the form rejected: each failed control is named with its message, so
	 * the caller reports field errors rather than a raw parse failure.
	 */
	public static final class FormValidationException extends RuntimeException {

		private final Map<String, String> fieldErrors;

		FormValidationException(Map<String, String> fieldErrors) {
			super("Form submission is invalid: " + fieldErrors);
			this.fieldErrors = Collections.unmodifiableMap(new LinkedHashMap<>(fieldErrors));
		}

		/**
		 * The failed control ids (the property names) with their validation messages.
		 * @return the field errors, in submission order.
		 */
		public Map<String, String> fieldErrors() {
			return this.fieldErrors;
		}

	}

}
