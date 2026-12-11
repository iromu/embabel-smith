/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.core.ToolGroupDescription;
import com.embabel.agent.core.ToolGroupMetadata;
import com.embabel.agent.core.ToolGroupPermission;

/**
 * The Kotlin metadata factory's JVM name is unspellable, so it is found by signature.
 *
 * @author Ivan Rodriguez
 */
public final class CodingToolGroups {

	/**
	 * The role a step declares to reach the file tools. It is a name the runtime's own
	 * trust vocabulary already carries, which is why this group registers by default.
	 */
	public static final String FILE_ROLE = "file";

	/**
	 * The role a step declares to reach the command tool. Off until asked: the command
	 * role sits in the tier vocabulary's highest band, not the default one.
	 */
	public static final String SHELL_ROLE = "shell";

	/** The roles this addon knows how to register, which is what a switch can name. */
	public static final Set<String> ROLES = Set.of(FILE_ROLE, SHELL_ROLE);

	private static final String FILE_DESCRIPTION = "Read, list, search and edit files inside the run's working "
			+ "root. A path that resolves outside that root is refused, naming the path and the root.";

	private static final String SHELL_DESCRIPTION = "Run a shell command inside the run's working root, with its "
			+ "exit code, captured output and a wall-clock limit.";

	/** The vendor recorded in both groups' asset coordinates. */
	private static final String VENDOR = "embabel-smith";

	/** The version recorded in both groups' asset coordinates. */
	private static final String VERSION = "1.0.0";

	private CodingToolGroups() {
	}

	/**
	 * The group the platform registers under {@link #FILE_ROLE}.
	 * @param fileTools the platform's file tools, already standing at the run root
	 * @return the {@code file} group
	 */
	public static ToolGroup fileGroup(CodingFileTools fileTools) {
		return ofTools(FILE_ROLE, FILE_DESCRIPTION, fileTools.tools());
	}

	/** A step that declares only {@code shell} is offered no file tool. */
	public static ToolGroup shellGroup(RunRoot root, Duration timeout, int maxOutputChars) {
		return ofTools(SHELL_ROLE, SHELL_DESCRIPTION,
				ConfiningTool.confine(List.of(CommandTool.tool(root, timeout, maxOutputChars)), root));
	}

	public static ToolGroup ofTools(String role, String description, List<Tool> tools) {
		return ToolGroup.Companion.ofTools(metadata(ToolGroupDescription.create(description, role), role), tools);
	}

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
