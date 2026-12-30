/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.core.ToolGroupDescription;
import com.embabel.agent.core.ToolGroupMetadata;
import com.embabel.agent.core.ToolGroupPermission;
import org.iromu.embabel.smith.builder.eval.BuilderAgentSpecTools;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// A step's toolGroups entry resolves only against ToolGroup beans in the context: a tool
// wired through the deploy's tools channel is unselectable by a spec and reaches no model.
@Configuration
public class ValidationToolGroup {

	/** The tool-group role a spec step declares to reach the validator. */
	public static final String ROLE = "validate";

	/** The vendor recorded in the group's asset coordinates. */
	private static final String VENDOR = "embabel-smith";

	/** The version recorded in the group's asset coordinates. */
	private static final String VERSION = "1.0.0";

	/**
	 * The group the platform registers under {@link #ROLE}, holding exactly the tool
	 * {@code eval.BuilderAgentSpecTools.validationTool()} authors.
	 * @param surface what the driver opened for this build; of it this tool uses only the
	 * memo, which answers an identical repeat of the same call from the first one
	 * @return the {@code validate} tool group
	 */
	@Bean
	public ToolGroup validateToolGroup(ToolSurface surface) {
		ToolGroupDescription description = ToolGroupDescription
			.create("Validates the agent spec a drafting step is about to return with the builder's own "
					+ "validator and reports its findings, so the step can re-draft against them.", ROLE);
		return ToolGroup.Companion.ofTools(metadata(description),
				List.of(BuilderAgentSpecTools.validationTool(surface)));
	}

	/**
	 * The group's metadata, built by calling the Kotlin companion factory this JVM cannot
	 * name.
	 * @param description the role and the text a model reads for the group
	 * @return metadata usable by {@code ToolGroup.Companion.ofTools}
	 * @throws IllegalStateException when the installed Embabel exposes no factory of that
	 * signature
	 */
	private static ToolGroupMetadata metadata(ToolGroupDescription description) {
		Object companion = ToolGroupMetadata.Companion;
		for (Method method : companion.getClass().getMethods()) {
			// The (ToolGroupDescription, role, vendor, permissions, version) overload.
			if (method.getParameterCount() == 5 && method.getParameterTypes()[0] == ToolGroupDescription.class
					&& method.getParameterTypes()[4] == String.class) {
				try {
					return (ToolGroupMetadata) method.invoke(companion, description, ROLE, VENDOR,
							Set.of(ToolGroupPermission.HOST_ACCESS), VERSION);
				}
				catch (ReflectiveOperationException ex) {
					throw new IllegalStateException("Failed to build the '" + ROLE + "' ToolGroupMetadata", ex);
				}
			}
		}
		throw new IllegalStateException(
				"No 5-arg ToolGroupMetadata(ToolGroupDescription, ...) factory found; " + "Embabel version mismatch?");
	}

}
