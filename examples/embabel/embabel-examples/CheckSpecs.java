/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.FormStepSpec;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationIssue;
import org.iromu.embabel.smith.specformat.validation.ValidationResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

public final class CheckSpecs {

	public static void main(String[] args) throws IOException {
		Path root = Path.of(args.length > 0 ? args[0] : ".").toAbsolutePath();
		AgentSpecValidator validator = new AgentSpecValidator();
		AgentSpecReader reader = new AgentSpecReader();
		List<Path> specs;
		try (Stream<Path> walk = Files.walk(root)) {
			specs = walk.filter(Files::isDirectory)
				.filter(p -> Files.isRegularFile(p.resolve("manifest.yml")))
				.sorted()
				.toList();
		}
		if (specs.isEmpty()) {
			System.out.println("no specs (directories with manifest.yml) under " + root);
			System.exit(0);
		}
		int failed = 0;
		int unplannable = 0;
		for (Path spec : specs) {
			ValidationResult result = validator.validate(spec);
			String name = root.relativize(spec).toString();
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
			String plan = planCheck(reader, spec);
			System.out.printf("    %-43s %s%n", "", plan);
			if (plan.startsWith("no plan")) {
				unplannable++;
			}
			if (!errors.isEmpty()) {
				failed++;
			}
		}
		System.out.printf("%n%d spec(s) checked, %d invalid, %d with no plan from UserInput or a declared starting type%n",
				specs.size(), failed, unplannable);

		// A spec that cannot plan on its own is not necessarily broken: a folder of
		// definitions is deployed as one source, and the planner sees every step that
		// source loads. So re-run the same reachability over each directory holding more
		// than one spec, which is how those examples are meant to be run.
		Set<Path> parents = new LinkedHashSet<>();
		for (Path spec : specs) {
			parents.add(spec.getParent());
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
			System.out.printf("%nsource-wide plan for %s/ (%d specs deployed together)%n",
					root.relativize(parent), siblings.size());
			for (Path spec : siblings) {
				System.out.printf("    %-36s %s%n", root.relativize(spec),
						planCheck(reader, spec, siblings));
			}
		}
		System.exit(Math.min(failed, 125));
	}

	/** Reachability for a spec deployed alone, from its own steps only. */
	private static String planCheck(AgentSpecReader reader, Path specDir) {
		return planCheck(reader, specDir, List.of(specDir));
	}

	/**
	 * Whether the spec's own steps can carry its run's entry points to its goal's output
	 * type, as a fixpoint over the steps whose declared inputs are all already available.
	 * The entry points are {@code UserInput} plus any starting type the goal declares — the
	 * run path supplies a class-resolvable declared starting type from the run's input, so a
	 * declared entry is a real way in; a dynamic declaration is seeded here with its run supply
	 * a named residual. Type names are compared by simple name, which is how a prompt binds
	 * them.
	 */
	private static String planCheck(AgentSpecReader reader, Path specDir, List<Path> source) {
		AgentSpec spec;
		try {
			spec = reader.read(specDir);
		}
		catch (IOException | RuntimeException ex) {
			return "plan: unreadable, not checked";
		}
		List<ActionStepSpec> allSteps = new ArrayList<>();
		List<FormStepSpec> allFormSteps = new ArrayList<>();
		for (Path member : source) {
			try {
				AgentSpec memberSpec = reader.read(member);
				allSteps.addAll(memberSpec.steps());
				allFormSteps.addAll(memberSpec.formSteps());
			}
			catch (IOException | RuntimeException ex) {
				return "plan: unreadable source, not checked";
			}
		}
		Set<String> seeds = new LinkedHashSet<>();
		seeds.add("UserInput");
		List<String> declared = spec.goal().startingInputTypeNames();
		if (declared != null) {
			for (String input : declared) {
				seeds.add(simple(input));
			}
		}
		Set<String> reachable = new HashSet<>(seeds);
		// A form step is a human-in-the-loop gate: the run parks there and the operator's
		// submission supplies the declared output type, so its output is a source — reachable
		// without an input, the way UserInput and a declared starting type are.
		for (FormStepSpec form : allFormSteps) {
			reachable.add(simple(form.outputTypeName()));
		}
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
			String entry = (declared != null && !declared.isEmpty()) ? String.join(" + ", simpleNames(declared))
					: "UserInput";
			return "plan: " + entry + " -> " + goalOutput;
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
