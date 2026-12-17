/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.core.ToolGroupDescription;
import com.embabel.agent.core.ToolGroupMetadata;
import com.embabel.agent.core.ToolGroupPermission;

// HOST_ACCESS is declared because Embabel offers only that and INTERNET_ACCESS; no group
// made here opens anything, and resolution is by role, so the set is a statement, not a gate.
public final class ToolGroups {

	// A group-publishing @Bean method in one of these classes is named for what it
	// publishes (`documentTools`, `traceTools`), not after its own class: Spring's
	// default bean name for
	// `@Configuration class BlueprintToolGroup` is already `blueprintToolGroup`, and an
	// @Bean
	// method of the same name is a BeanDefinitionOverrideException at context start-up.

	/** The vendor recorded in every builder group's asset coordinates. */
	private static final String VENDOR = "embabel-smith";

	/** The version recorded in every builder group's asset coordinates. */
	private static final String VERSION = "1.0.0";

	private ToolGroups() {
	}

	public static ToolGroup ofTools(String role, String description, List<Tool> tools) {
		return ToolGroup.Companion.ofTools(metadata(ToolGroupDescription.create(description, role), role), tools);
	}

	/**
	 * The group's metadata, built by calling the Kotlin companion factory this JVM cannot
	 * name.
	 * @param description the role and the text a model reads for the group
	 * @param role the group's role, which is also its identity in the registry
	 * @return metadata usable by {@code ToolGroup.Companion.ofTools}
	 */
	private static ToolGroupMetadata metadata(ToolGroupDescription description, String role) {
		Object companion = ToolGroupMetadata.Companion;
		for (Method method : companion.getClass().getMethods()) {
			// The (ToolGroupDescription, role, vendor, permissions, version) overload.
			if (method.getParameterCount() == 5 && method.getParameterTypes()[0] == ToolGroupDescription.class
					&& method.getParameterTypes()[4] == String.class) {
				try {
					return (ToolGroupMetadata) method.invoke(companion, description, role, VENDOR,
							Set.of(ToolGroupPermission.HOST_ACCESS), VERSION);
				}
				catch (ReflectiveOperationException ex) {
					throw new IllegalStateException("Failed to build the '" + role + "' ToolGroupMetadata", ex);
				}
			}
		}
		throw new IllegalStateException(
				"No 5-arg ToolGroupMetadata(ToolGroupDescription, ...) factory found; " + "Embabel version mismatch?");
	}

}
