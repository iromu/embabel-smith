/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import com.embabel.smith.common.io.AgentSpecReader;
import com.embabel.smith.common.model.ActionStepSpec;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.validation.AgentSpecValidator;
import com.embabel.smith.common.validation.ValidationIssue;
import com.embabel.smith.common.validation.ValidationResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Checks every pack under a directory two ways: with the project's own
 * {@link AgentSpecValidator}, which decides whether a pack is well-formed, and with a
 * forward reachability pass, which decides whether a run could plan a path from
 * {@code UserInput} to the goal's output through the pack's own steps.
 * <p>
 * The second pass exists because the two verdicts differ exactly where a pack dropped a
 * deterministic action. A step that declares an input nothing in the pack produces is
 * well-formed — the type resolves, its prompt binds — yet the planner can never fire it,
 * so a pack that reads VALID has no plan. That gap is a fact about the pack, not a format
 * violation, so it is reported beside the validator's verdict rather than folded into it.
 * <p>
 * Exit code is the number of packs with at least one error, capped at 125.
 */
public final class CheckSpecs {

	public static void main(String[] args) throws IOException {
		Path root = Path.of(args.length > 0 ? args[0] : ".").toAbsolutePath();
		AgentSpecValidator validator = new AgentSpecValidator();
		AgentSpecReader reader = new AgentSpecReader();
		List<Path> packs;
		try (Stream<Path> walk = Files.walk(root)) {
			packs = walk.filter(Files::isDirectory)
				.filter(p -> Files.isRegularFile(p.resolve("manifest.yml")))
				.sorted()
				.toList();
		}
		if (packs.isEmpty()) {
			System.out.println("no packs (directories with manifest.yml) under " + root);
			System.exit(0);
		}
		int failed = 0;
		int unplannable = 0;
		for (Path pack : packs) {
			ValidationResult result = validator.validate(pack);
			String name = root.relativize(pack).toString();
			List<ValidationIssue> errors = result.errors();
			System.out.printf("%-46s %s%n", name, errors.isEmpty() ? "VALID" : "INVALID");
			for (ValidationIssue issue : errors) {
				System.out.printf("    ERROR    %-34s %s%s%n", issue.code(), issue.message(),
						issue.location() == null ? "" : "  [" + issue.location() + "]");
			}
			for (ValidationIssue issue : result.advisories()) {
				System.out.printf("    advisory %-34s %s%s%n", issue.code(), issue.message(),
						issue.location() == null ? "" : "  [" + issue.location() + "]");
			}
			String plan = planCheck(reader, pack);
			System.out.printf("    %-43s %s%n", "", plan);
			if (plan.startsWith("no plan")) {
				unplannable++;
			}
			if (!errors.isEmpty()) {
				failed++;
			}
		}
		System.out.printf("%n%d pack(s) checked, %d invalid, %d with no plan from UserInput%n",
				packs.size(), failed, unplannable);

		// A pack that cannot plan on its own is not necessarily broken: a folder of
		// definitions is deployed as one source, and the planner sees every step that
		// source loads. So re-run the same reachability over each directory holding more
		// than one pack, which is how those examples are meant to be run.
		Set<Path> parents = new LinkedHashSet<>();
		for (Path pack : packs) {
			parents.add(pack.getParent());
		}
		for (Path parent : parents) {
			List<Path> siblings;
			try (Stream<Path> kids = Files.list(parent)) {
				siblings = kids.filter(Files::isDirectory)
					.filter(p -> Files.isRegularFile(p.resolve("manifest.yml")))
					.sorted()
					.toList();
			}
			if (siblings.size() < 2) {
				continue;
			}
			System.out.printf("%nsource-wide plan for %s/ (%d packs deployed together)%n",
					root.relativize(parent), siblings.size());
			for (Path pack : siblings) {
				System.out.printf("    %-36s %s%n", root.relativize(pack),
						planCheck(reader, pack, siblings));
			}
		}
		System.exit(Math.min(failed, 125));
	}

	/** Reachability for a pack deployed alone, from its own steps only. */
	private static String planCheck(AgentSpecReader reader, Path pack) {
		return planCheck(reader, pack, List.of(pack));
	}

	/**
	 * Whether the pack's own steps can carry {@code UserInput} to its goal's output type,
	 * as a fixpoint over the steps whose declared inputs are all already available. Type
	 * names are compared by simple name, which is how a prompt binds them.
	 */
	private static String planCheck(AgentSpecReader reader, Path pack, List<Path> source) {
		AgentSpec spec;
		try {
			spec = reader.read(pack);
		}
		catch (IOException | RuntimeException ex) {
			return "plan: unreadable, not checked";
		}
		List<ActionStepSpec> allSteps = new ArrayList<>();
		for (Path member : source) {
			try {
				allSteps.addAll(reader.read(member).steps());
			}
			catch (IOException | RuntimeException ex) {
				return "plan: unreadable source, not checked";
			}
		}
		Set<String> reachable = new HashSet<>(Set.of("UserInput"));
		List<ActionStepSpec> unusable = new ArrayList<>(allSteps);
		boolean grew = true;
		while (grew) {
			grew = false;
			for (ActionStepSpec step : new ArrayList<>(unusable)) {
				Set<String> inputs = simpleNames(step.inputTypeNames());
				if (reachable.containsAll(inputs)) {
					reachable.add(simple(step.outputTypeName()));
					unusable.remove(step);
					grew = true;
				}
			}
		}
		String goalOutput = simple(spec.goal().outputTypeName());
		if (reachable.contains(goalOutput)) {
			return "plan: UserInput -> " + goalOutput;
		}
		Set<String> missing = new LinkedHashSet<>();
		for (ActionStepSpec step : allSteps) {
			for (String input : simpleNames(step.inputTypeNames())) {
				if (!reachable.contains(input)) {
					missing.add(input);
				}
			}
		}
		return "no plan to " + goalOutput + " — no step produces " + String.join(", ", missing);
	}

	private static Set<String> simpleNames(List<String> typeNames) {
		Set<String> names = new LinkedHashSet<>();
		for (String typeName : typeNames) {
			names.add(simple(typeName));
		}
		return names;
	}

	private static String simple(String typeName) {
		return typeName.substring(typeName.lastIndexOf('.') + 1);
	}

}
