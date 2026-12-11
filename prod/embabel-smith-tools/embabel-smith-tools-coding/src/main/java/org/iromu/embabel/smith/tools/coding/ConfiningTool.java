/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.agent.api.tool.DelegatingTool;
import com.embabel.agent.api.tool.Tool;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Adds the symlink-following path check the platform's lexical check cannot.
 *
 * @author Ivan Rodriguez
 */
public final class ConfiningTool implements DelegatingTool {

	/**
	 * Upstream names the content search's selector {@code globPattern}, not {@code glob};
	 * a location argument missing from this set reaches the walk unchecked.
	 */
	static final Set<String> LOCATION_ARGUMENTS = Set.of("path", "glob", "globPattern", "workingDirectory");

	/**
	 * The cap applies only to methods that answer with a list of matches; truncating a
	 * single-value answer would make this a different tool from the one the platform
	 * describes.
	 */
	static final Set<String> SEARCH_TOOLS = Set.of("findFiles", "findPatternInProject");

	/**
	 * Stated rather than tuned per deployment: a knob invites raising it until the
	 * listing stops meaning anything.
	 */
	public static final int SEARCH_CAP = 200;

	private static final ObjectMapper JSON = new ObjectMapper();

	private final Tool delegate;

	private final RunRoot root;

	private final ReadPathLog reads;

	ConfiningTool(Tool delegate, RunRoot root) {
		this(delegate, root, new ReadPathLog());
	}

	ConfiningTool(Tool delegate, RunRoot root, ReadPathLog reads) {
		this.delegate = delegate;
		this.root = root;
		this.reads = reads;
	}

	@Override
	public Tool getDelegate() {
		return this.delegate;
	}

	@Override
	public Tool.Definition getDefinition() {
		return this.delegate.getDefinition();
	}

	@Override
	public Tool.Result call(String input) {
		return settled(input, () -> this.delegate.call(input));
	}

	@Override
	public Tool.Result call(String input, com.embabel.agent.api.tool.ToolCallContext context) {
		return settled(input, () -> this.delegate.call(input, context));
	}

	/**
	 * The refusal is worked out before the delegate is touched, so a call aimed outside
	 * the root never reaches the platform's instance.
	 */
	private Tool.Result settled(String input, java.util.function.Supplier<Tool.Result> call) {
		JsonNode arguments = arguments(input);
		String refusal = refusalFor(arguments);
		if (refusal != null) {
			return Tool.Result.error(refusal);
		}
		return bounded(recorded(arguments, call.get()));
	}

	private Tool.Result recorded(JsonNode arguments, Tool.Result result) {
		String tool = getDefinition().getName();
		if (result instanceof Tool.Result.Error || !ReadPathLog.records(tool)) {
			return result;
		}
		// A search is recorded against the directory it searched, because its argument is
		// a pattern rather than a location and a record naming a pattern reads as a file
		// that no file matches.
		String file = (SEARCH_TOOLS.contains(tool)) ? this.root.path().toString() : touched(arguments);
		this.reads.record(file, tool, this.root.path().toString());
		return result;
	}

	private String touched(JsonNode arguments) {
		String requested = location(arguments);
		if (requested == null) {
			return this.root.path().toString();
		}
		try {
			return this.root.resolve(requested).toString();
		}
		catch (RunRoot.EscapesRootException ex) {
			// Unreachable on the ordinary route, since refusalFor refused this call
			// first. Named as the root rather than as the escape, so a record never
			// states a path outside the root.
			return this.root.path().toString();
		}
	}

	/**
	 * {@code findFiles} answers with a list artifact beside its JSON text and
	 * {@code findPatternInProject} with joined lines; any other shape is returned
	 * untouched.
	 */
	private Tool.Result bounded(Tool.Result result) {
		if (!SEARCH_TOOLS.contains(getDefinition().getName()) || result instanceof Tool.Result.Error) {
			return result;
		}
		if (result instanceof Tool.Result.WithArtifact artifact && artifact.getArtifact() instanceof List<?> paths) {
			return (paths.size() <= SEARCH_CAP) ? result : capped(paths.stream().map(String::valueOf).toList(), true);
		}
		if (result instanceof Tool.Result.Text text) {
			List<String> lines = text.getContent().lines().toList();
			return (lines.size() <= SEARCH_CAP) ? result : capped(lines, false);
		}
		return result;
	}

	/**
	 * The over-cap statement is in the result rather than a log line, because the model
	 * deciding whether to narrow the search is the one reading it.
	 */
	private static Tool.Result capped(List<String> found, boolean carried) {
		List<String> kept = List.copyOf(found.subList(0, SEARCH_CAP));
		int omitted = found.size() - SEARCH_CAP;
		String statement = "[cap reached: " + SEARCH_CAP + " of " + found.size() + " " + unit(carried) + " listed; the "
				+ "other " + omitted + " were not returned, so this is not the whole answer. Narrow the pattern or the "
				+ "glob and search again.]";
		return (carried) ? Tool.Result.withArtifact(listed(kept) + "\n" + statement, kept)
				: Tool.Result.text(String.join("\n", kept) + "\n" + statement);
	}

	private static String unit(boolean carried) {
		return (carried) ? "matching paths" : "reported lines";
	}

	private static String listed(List<String> kept) {
		return JSON.writeValueAsString(kept);
	}

	/** Parsed once so the confinement check and the read record see the same values. */
	private static JsonNode arguments(String input) {
		if (input == null || input.isBlank()) {
			return null;
		}
		final JsonNode parsed;
		try {
			parsed = JSON.readTree(input);
		}
		catch (RuntimeException ex) {
			// Not JSON: nothing to aim anywhere. The delegate's own argument parsing is
			// the thing that reports a malformed call, which is its business and its
			// message.
			return null;
		}
		return (parsed != null && parsed.isObject()) ? parsed : null;
	}

	String refusalFor(JsonNode arguments) {
		if (arguments == null) {
			return null;
		}
		for (Map.Entry<String, JsonNode> entry : arguments.properties()) {
			String requested = locationOf(entry);
			if (requested == null) {
				continue;
			}
			try {
				this.root.resolve(requested);
			}
			catch (RunRoot.EscapesRootException ex) {
				return ex.getMessage();
			}
		}
		return null;
	}

	private static String location(JsonNode arguments) {
		if (arguments == null) {
			return null;
		}
		for (Map.Entry<String, JsonNode> entry : arguments.properties()) {
			String requested = locationOf(entry);
			if (requested != null) {
				return requested;
			}
		}
		return null;
	}

	private static String locationOf(Map.Entry<String, JsonNode> entry) {
		if (!LOCATION_ARGUMENTS.contains(entry.getKey()) || !entry.getValue().isTextual()) {
			return null;
		}
		return entry.getValue().asString();
	}

	public static List<Tool> confine(List<Tool> tools, RunRoot root) {
		return confine(tools, root, new ReadPathLog());
	}

	public static List<Tool> confine(List<Tool> tools, RunRoot root, ReadPathLog reads) {
		return tools.stream().map((tool) -> confine(tool, root, reads)).toList();
	}

	public static Tool confine(Tool tool, RunRoot root) {
		return confine(tool, root, new ReadPathLog());
	}

	/**
	 * An already-confined tool keeps its original log, so a group's log must reach the
	 * first confine its tools see.
	 */
	public static Tool confine(Tool tool, RunRoot root, ReadPathLog reads) {
		return (tool instanceof ConfiningTool) ? tool : new ConfiningTool(tool, root, reads);
	}

}
