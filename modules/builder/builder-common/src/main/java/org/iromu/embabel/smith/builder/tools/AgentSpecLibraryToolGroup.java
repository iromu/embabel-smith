/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.core.ToolGroup;
import org.iromu.embabel.smith.builder.retrieval.LexicalScorer;
import org.iromu.embabel.smith.builder.retrieval.RetrievalCuration;
import org.iromu.embabel.smith.builder.retrieval.SpecEntries;
import org.iromu.embabel.smith.builder.retrieval.SpecEntry;
import org.iromu.embabel.smith.builder.retrieval.SpecRanker;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.FolderSpecSource;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Folder sources only: resolving a git: source spawns git and writes a source cache, and
// the tool surface never spawns a subprocess or writes.
@Configuration
public class AgentSpecLibraryToolGroup {

	/** The tool-group role a spec step declares to see the library. */
	public static final String ROLE = "library";

	/** Lists the specs in the library the driver opened. */
	public static final String LIST_SPECS = "list_specs";

	/** Ranks the library against a task description. */
	public static final String RANK_SPECS = "rank_specs";

	/** The task argument of {@link #RANK_SPECS}. */
	public static final String QUERY = "query";

	/** How many ranked hits the tool reports. */
	static final int TOP_K = 10;

	/**
	 * The group the platform registers under {@link #ROLE}.
	 * @param surface what the driver opened for this build
	 * @return the {@code library} tool group
	 */
	@Bean
	public ToolGroup libraryTools(ToolSurface surface) {
		return ToolGroups.ofTools(ROLE, "See the agent specs already in this build's library: list them, or rank "
				+ "them against a task description. The library is the directory the operator named, never a path "
				+ "you choose.", List.of(listSpecs(surface), rankSpecs(surface)));
	}

	private static Tool listSpecs(ToolSurface surface) {
		return Tool.Companion.of(LIST_SPECS,
				"List the agent specs in the library this build was given, with the hash and validation status "
						+ "recorded for each. No arguments.",
				Tool.InputSchema.of(), Tool.Metadata.DEFAULT, (Tool.Function) (arguments) -> Tool.Result
					.text(ToolOutput.cap(surface.remembered(LIST_SPECS, arguments, () -> listing(surface)))));
	}

	private static Tool rankSpecs(ToolSurface surface) {
		return Tool.Companion.of(RANK_SPECS,
				"Rank the library against a task description and return the top hits with their scores, using the "
						+ "builder's own lexical scorer. Pass the task in your own words.",
				Tool.InputSchema
					.of(Tool.Parameter.string(QUERY, "What you are trying to build or reuse, in a sentence", true)),
				Tool.Metadata.DEFAULT,
				(Tool.Function) (arguments) -> Tool.Result.text(ToolOutput.cap(surface.remembered(RANK_SPECS, arguments,
						() -> ranking(surface, ToolArguments.string(arguments, QUERY))))));
	}

	/**
	 * The library as one line per spec.
	 * @param surface the driver's opened library
	 * @return the listing, or the reason there is none
	 */
	static String listing(ToolSurface surface) {
		ResolvedSpecSource resolved = resolve(surface);
		if (resolved == null) {
			return "This build was given no spec library, so there is nothing to list.";
		}
		List<String> lines = new ArrayList<>(resolved.warnings());
		lines.add(resolved.specs().size() + " agent specs in " + resolved.origin().uri() + ":");
		resolved.specs()
			.stream()
			.sorted(Comparator.comparing(ResolvedSpec::name))
			.forEach((spec) -> lines
				.add("  " + spec.name() + " (" + spec.contentHash() + ", validated=" + spec.validationOk() + ")"));
		return String.join("\n", lines);
	}

	/**
	 * The library ranked against a task. The scorer and the curation rules are the
	 * builder's own, so the order a step sees is the order the studio's retrieval gives.
	 * @param surface the driver's opened library
	 * @param query the task as the model phrased it
	 * @return the ranked hits, or the reason there are none
	 */
	static String ranking(ToolSurface surface, String query) {
		if (query.isBlank()) {
			return RANK_SPECS + " needs the '" + QUERY + "' argument: what you are trying to build or reuse.";
		}
		ResolvedSpecSource resolved = resolve(surface);
		if (resolved == null) {
			return "This build was given no spec library, so nothing can be ranked.";
		}
		List<SpecEntry> entries = entries(resolved);
		if (entries.isEmpty()) {
			return "The library at " + resolved.origin().uri() + " holds no readable agent spec to rank.";
		}
		SpecRanker ranker = new SpecRanker(new LexicalScorer());
		List<SpecRanker.ScoredEntry> curated = new RetrievalCuration().curate(ranker.rank(query, entries, TOP_K),
				(entry) -> null, TOP_K);
		if (curated.isEmpty()) {
			return "Nothing in the library matched '" + query + "'.";
		}
		List<String> lines = new ArrayList<>();
		lines.add(curated.size() + " library specs ranked for that task:");
		curated.forEach((scored) -> lines
			.add("  " + scored.entry().name() + " — " + scored.score() + " — " + scored.entry().description()));
		return String.join("\n", lines);
	}

	private static ResolvedSpecSource resolve(ToolSurface surface) {
		Path root = surface.libraryRoot();
		return (root != null) ? new FolderSpecSource("folder:" + root, root).resolve() : null;
	}

	private static List<SpecEntry> entries(ResolvedSpecSource resolved) {
		AgentSpecReader reader = new AgentSpecReader();
		List<SpecEntry> entries = new ArrayList<>();
		for (ResolvedSpec spec : resolved.specs()) {
			try {
				AgentSpec read = reader.read(spec.root());
				entries.add(SpecEntries.of(read));
			}
			catch (Exception ex) {
				// A spec that will not read is a spec retrieval cannot offer. It is left
				// out rather than failing the call, because the source already reported
				// the specs it validated and a step reading a listing needs the rest of
				// them.
			}
		}
		return entries;
	}

}
