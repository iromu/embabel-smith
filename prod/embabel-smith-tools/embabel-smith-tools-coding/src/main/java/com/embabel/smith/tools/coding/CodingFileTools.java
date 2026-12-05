/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.tools.coding;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.tools.file.FileReadTools;
import com.embabel.agent.tools.file.FileTools;
import com.embabel.agent.tools.file.FileWriteTools;
import com.embabel.agent.tools.file.LocalDirectory;
import com.embabel.agent.tools.file.PatternSearch;

/**
 * The platform's own file tools, standing at one run root.
 *
 * <p>
 * Publishes three instances (read, write, search) deduplicated by tool name; drops the
 * platform's {@code editFile} and replaces it with {@link TargetedEditTool} because the
 * platform's version rewrites every occurrence without naming the path. Writes are off
 * with nothing configured — {@code readWrite} is constructed only when
 * {@code smith.tools.coding.writes} says so, so an untouched deployment offers reads but
 * no writers. The edit tool follows the same switch. Held as a bean so a host can report
 * which paths a run touched through {@link ReadPathLog}.
 *
 * @author Ivan Rodriguez
 */
public final class CodingFileTools {

	/** The offered write method this addon supersedes with its own. */
	public static final Set<String> SUPERSEDED_TOOLS = Set.of(TargetedEditTool.EDIT_FILE);

	/** The description the search instance carries for the root. */
	private static final String DIRECTORY_DESCRIPTION = "The run root: the directory this deployment is confined to.";

	private final RunRoot root;

	private final FileReadTools readTools;

	private final FileWriteTools writeTools;

	private final PatternSearch searchTools;

	private final ReadPathLog reads;

	private CodingFileTools(RunRoot root, FileReadTools readTools, FileWriteTools writeTools, PatternSearch searchTools,
			ReadPathLog reads) {
		this.root = root;
		this.readTools = readTools;
		this.writeTools = writeTools;
		this.searchTools = searchTools;
		this.reads = reads;
	}

	// Build the platform instances at one root, with a writer only if asked for one.
	public static CodingFileTools at(RunRoot root, boolean writes, ReadPathLog reads) {
		String path = root.path().toString();
		return new CodingFileTools(root, FileTools.readOnly(path), writes ? FileTools.readWrite(path) : null,
				new LocalDirectory(path, DIRECTORY_DESCRIPTION), reads);
	}

	/**
	 * The reader, which is also the instance that records what was read.
	 * @return the platform's read-only file tools
	 */
	public FileReadTools readTools() {
		return this.readTools;
	}

	// The writer, if this deployment built one.
	public FileWriteTools writeTools() {
		return this.writeTools;
	}

	// Whether a writer was built, which is the same question as whether an edit tool is
	// offered.
	public boolean writes() {
		return this.writeTools != null;
	}

	// The content search.
	public PatternSearch searchTools() {
		return this.searchTools;
	}

	// The tools the file group offers: deduplicated by name, minus SUPERSEDED_TOOLS, plus
	// the addon's targeted edit when writes are on. Every tool is confined to the root.
	public List<Tool> tools() {
		Map<String, Tool> offered = new LinkedHashMap<>();
		Tool.fromInstance(this.readTools).forEach((tool) -> offered.putIfAbsent(name(tool), tool));
		if (this.writeTools != null) {
			Tool.fromInstance(this.writeTools).forEach((tool) -> offered.putIfAbsent(name(tool), tool));
		}
		Tool.fromInstance(this.searchTools).forEach((tool) -> offered.putIfAbsent(name(tool), tool));
		SUPERSEDED_TOOLS.forEach(offered::remove);
		List<Tool> withEdit = new ArrayList<>(offered.values());
		if (this.writeTools != null) {
			withEdit.add(TargetedEditTool.tool(this.root));
		}
		return ConfiningTool.confine(withEdit, this.root, this.reads);
	}

	private static String name(Tool tool) {
		return tool.getDefinition().getName();
	}

}
