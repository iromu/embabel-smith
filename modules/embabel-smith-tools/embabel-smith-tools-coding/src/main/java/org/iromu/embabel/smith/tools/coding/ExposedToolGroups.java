/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.tools.file.FileTools;
import com.embabel.agent.tools.file.LocalDirectory;

/**
 * The closed vocabulary behind {@code embabel-smith.tools.expose.<role>}: an unknown name
 * is refused, never resolved to nothing.
 *
 * @author Ivan Rodriguez
 */
public final class ExposedToolGroups {

	/** The platform's read-only file tools at the run root. */
	public static final String FILE_READ = "file-read";

	// The read-write tools carry the reads too, plus the addon's targeted edit.
	public static final String FILE_WRITE = "file-write";

	/** The platform's directory listing and content search over the root. */
	public static final String SEARCH = "search";

	/** The addon's command tool: one {@code bash -lc} inside the root. */
	public static final String COMMAND = "command";

	/** The whole vocabulary an expose entry may name. */
	public static final Set<String> CAPABILITIES = Set.of(FILE_READ, FILE_WRITE, SEARCH, COMMAND);

	/** The property prefix every composed role is declared under. */
	public static final String PREFIX = "embabel-smith.tools.expose.";

	/** The description the search instance carries for the root. */
	private static final String DIRECTORY_DESCRIPTION = "The run root: the directory this deployment is confined to.";

	private ExposedToolGroups() {
	}

	// One ReadPathLog for composed roles and the file group alike, so a read is recorded
	// once no matter which door answered it.
	public static List<ToolGroup> groups(Map<String, List<String>> expose, RunRoot root, Duration timeout,
			int maxOutputChars, ReadPathLog reads) {
		List<ToolGroup> groups = new ArrayList<>();
		for (String role : new TreeSet<>(expose.keySet())) {
			List<String> capabilities = expose.get(role);
			groups.add(group(role, capabilities, root, timeout, maxOutputChars, reads));
		}
		return groups;
	}

	private static ToolGroup group(String role, List<String> capabilities, RunRoot root, Duration timeout,
			int maxOutputChars, ReadPathLog reads) {
		String property = PREFIX + role;
		if (capabilities == null || capabilities.isEmpty()) {
			throw new IllegalStateException(property + " names a role but no capability, so it would register a "
					+ "group that offers nothing. Name one of " + vocabulary() + ".");
		}
		Map<String, Tool> offered = new LinkedHashMap<>();
		for (String capability : capabilities) {
			toolsFor(property, capability, root, timeout, maxOutputChars)
				.forEach((tool) -> offered.putIfAbsent(name(tool), tool));
		}
		CodingFileTools.SUPERSEDED_TOOLS.forEach(offered::remove);
		List<Tool> withEdit = new ArrayList<>(offered.values());
		if (capabilities.contains(FILE_WRITE)) {
			withEdit.add(TargetedEditTool.tool(root));
		}
		return CodingToolGroups.ofTools(role, describe(role, capabilities),
				ConfiningTool.confine(withEdit, root, reads));
	}

	private static List<Tool> toolsFor(String property, String capability, RunRoot root, Duration timeout,
			int maxOutputChars) {
		if (!CAPABILITIES.contains(capability)) {
			throw new IllegalStateException(property + " names '" + capability
					+ "', which is not one of the capabilities this addon " + "exposes " + vocabulary() + "."
					+ (looksLikeAClass(capability)
							? " It is not instantiated: this addon builds a composed role only from the names above, "
									+ "never from a class a property names."
							: "")
					+ " Remove the entry or correct the spelling.");
		}
		String path = root.path().toString();
		return switch (capability) {
			case FILE_READ -> Tool.fromInstance(FileTools.readOnly(path));
			case FILE_WRITE -> Tool.fromInstance(FileTools.readWrite(path));
			case SEARCH -> Tool.fromInstance(new LocalDirectory(path, DIRECTORY_DESCRIPTION));
			default -> List.of(CommandTool.tool(root, timeout, maxOutputChars));
		};
	}

	// Whether an entry reads as a class name rather than a capability, which is the case
	// the message has to answer directly.
	private static boolean looksLikeAClass(String capability) {
		String trimmed = capability.trim();
		return trimmed.contains(".") || (!trimmed.isEmpty() && Character.isUpperCase(trimmed.charAt(0)));
	}

	// The text a model reads for a composed role.
	private static String describe(String role, List<String> capabilities) {
		return "Operator-composed role '" + role + "': the capabilities this deployment named ("
				+ String.join(", ", capabilities) + "), each confined to the run root.";
	}

	// The vocabulary, sorted, so a refusal lists it the same way every time.
	private static String vocabulary() {
		return new TreeSet<>(CAPABILITIES).toString();
	}

	private static String name(Tool tool) {
		return tool.getDefinition().getName();
	}

}
