/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.adapter;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.core.ToolGroupDescription;
import com.embabel.agent.core.ToolGroupMetadata;
import com.embabel.agent.core.ToolGroupPermission;

// ToolGroupMetadata's only factory is a Kotlin companion operator invoke, name-mangled and unreachable from Java.
/**
 * Builds the shell ToolGroup from Java.
 *
 * @author Ivan Rodriguez
 */
public final class ShellToolGroupFactory {

	private ShellToolGroupFactory() {
	}

	public static ToolGroup shellGroup() {
		ToolGroupDescription description = ToolGroupDescription
			.create("Executes shell commands on the host and returns their output", ShellToolGroup.ROLE);
		ToolGroupMetadata metadata = metadata(description);
		return ToolGroup.Companion.ofTools(metadata, List.of(ShellCommandTool.tool()));
	}

	private static ToolGroupMetadata metadata(ToolGroupDescription description) {
		Object companion = ToolGroupMetadata.Companion;
		for (Method method : companion.getClass().getMethods()) {
			// The (ToolGroupDescription, name, provider, permissions, version) overload.
			if (method.getParameterCount() == 5 && method.getParameterTypes()[0] == ToolGroupDescription.class
					&& method.getParameterTypes()[4] == String.class) {
				try {
					return (ToolGroupMetadata) method.invoke(companion, description, ShellToolGroup.ROLE,
							"embabel-smith", Set.of(ToolGroupPermission.HOST_ACCESS), "1.0.0");
				}
				catch (ReflectiveOperationException ex) {
					throw new IllegalStateException("Failed to build shell ToolGroupMetadata", ex);
				}
			}
		}
		throw new IllegalStateException(
				"No 5-arg ToolGroupMetadata(ToolGroupDescription, ...) factory found; Embabel version mismatch?");
	}

}
