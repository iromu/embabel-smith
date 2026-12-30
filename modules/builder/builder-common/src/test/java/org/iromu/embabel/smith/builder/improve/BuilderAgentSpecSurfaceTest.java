/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.improve;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.builder.eval.EvalTask;
import org.iromu.embabel.smith.builder.eval.InvokerFactory;
import org.iromu.embabel.smith.builder.publish.PublishResult;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.FolderSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.iromu.embabel.smith.trace.TraceStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

// The loop must mutate the spec source tree, not the classloader copy BuilderAgentSpecPaths answers: a rewrite of target/classes is overwritten by the next build and nobody reads it.
class BuilderAgentSpecSurfaceTest {

	@TempDir
	Path tmp;

	private final AgentSpecWriter writer = new AgentSpecWriter();

	private final InvokerFactory passingInvoker = spec -> input -> "pass";

	private final List<EvalTask> tasks = List.of(new EvalTask("t", "in", "pass"));

	/**
	 * The spec this suite lays out: one step, whose prompt carries the surface marker.
	 */
	private static final String SPEC = "extract";

	private static final String STEP = "s1";

	/** Where the specs sit below the builder module, in the shape a checkout has. */
	private static final Path SPECS = Path.of("modules", "builder", "builder-common", "src", "main", "resources",
			"specs");

	/** The built copy the class loader would answer with, laid down as the decoy. */
	private static final Path BUILT_SPECS = Path.of("modules", "builder", "builder-common", "target", "classes",
			"specs");

	@Test
	void theSurfaceOfThisCheckoutIsTheSpecSourceTree() throws IOException {
		Path root = BuilderAgentSpecSurface.root();

		assertThat(root.toString().replace(java.io.File.separatorChar, '/'))
			.as("the surface is the source tree, naming the module path it resolved")
			.endsWith("modules/builder/builder-common/src/main/resources/specs");
		assertThat(root.toString().replace(java.io.File.separatorChar, '/')).doesNotContain("target/classes");
		// The specs the builder actually ships are readable there, so this is the surface
		// and not an empty directory that happens to have the right name.
		assertThat(Files.isRegularFile(root.resolve("builder-spec-one-shot").resolve("manifest.yml"))).isTrue();
	}

	@Test
	void walkingUpFromABuildOutputFindsTheSourceTreeAndNotTheBuiltCopy() throws IOException {
		Path checkout = fakeCheckout("SOURCE-V1");

		// Surefire's working directory is the module, and a run from a build output sits
		// beside the decoy; either way the walk must land on the source tree.
		Path start = checkout.resolve(BUILT_SPECS).getParent();
		Path root = BuilderAgentSpecSurface.rootFrom(start);

		assertThat(root).isEqualTo(checkout.resolve(SPECS));
		assertThat(root).isNotEqualTo(checkout.resolve(BUILT_SPECS));
	}

	@Test
	void theLoopReadsTheStepFileItEditsInTheSourceSurface() throws IOException {
		Path checkout = fakeCheckout("SOURCE-V1");
		Path root = BuilderAgentSpecSurface.rootFrom(checkout.resolve(BUILT_SPECS).getParent());
		SpecSource surface = new FolderSpecSource("folder:" + root, root);

		TraceStore store = new InMemoryTraceStore();
		store.append(TestFixtures.failedTrace("r1", SPEC, "input", TestFixtures.step(STEP, "failed", "bad")));

		List<AgentSpec> deployed = new ArrayList<>();
		runLoop(surface, store, deployed);
		// Mutation "surface resolves to target/classes": the decoy prompt is deployed and
		// this is the assertion that fails.
		assertThat(prompts(deployed)).contains("SOURCE-V1 {{userInput.content}} [revised]");
		assertThat(prompts(deployed)).noneMatch(prompt -> prompt.contains("STALE-BUILT-COPY"));

		// The edit a candidate makes is a write to the source step file. Re-passing the
		// surface must deploy the edited text, which a loop holding the built copy — or
		// holding one read of the spec — cannot do.
		Path stepFile = root.resolve(SPEC).resolve("steps").resolve(STEP + ".yml");
		Files.writeString(stepFile, Files.readString(stepFile).replace("SOURCE-V1", "SOURCE-V2"),
				StandardCharsets.UTF_8);

		List<AgentSpec> secondPass = new ArrayList<>();
		runLoop(surface, store, secondPass);

		assertThat(prompts(secondPass)).contains("SOURCE-V2 {{userInput.content}} [revised]");
	}

	@Test
	void anInstalledBinaryWithNoSourceTreeIsRefusedAndNotFallenBackOntoTheBuiltCopy() throws IOException {
		// The shape of an installed deployment: only the built copy exists.
		Path installed = this.tmp.resolve("installed");
		Path specDir = installed.resolve(BUILT_SPECS).resolve(SPEC);
		this.writer.write(TestFixtures.specWithPrompt(SPEC, STEP, "STALE-BUILT-COPY"), specDir);

		assertThatThrownBy(() -> BuilderAgentSpecSurface.rootFrom(installed)).isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("cannot locate the builder's spec sources")
			.hasMessageContaining("needs the source tree")
			.hasMessageContaining(installed.toString());
	}

	/**
	 * A checkout-shaped tree holding the spec twice: once in the source surface with the
	 * given prompt, once in the build output as the decoy a wrong resolution would
	 * deploy.
	 */
	private Path fakeCheckout(String sourcePrompt) throws IOException {
		Path checkout = this.tmp.resolve("checkout");
		this.writer.write(TestFixtures.specWithPrompt(SPEC, STEP, sourcePrompt), checkout.resolve(SPECS).resolve(SPEC));
		this.writer.write(TestFixtures.specWithPrompt(SPEC, STEP, "STALE-BUILT-COPY"),
				checkout.resolve(BUILT_SPECS).resolve(SPEC));
		return checkout;
	}

	/** One held pass over {@code surface}, recording every spec the gate deployed. */
	private void runLoop(SpecSource surface, TraceStore store, List<AgentSpec> deployed) {
		ImprovementLoop loop = new ImprovementLoop(surface, store, (current, feedback) -> current + " [revised]", p -> {
			deployed.add(p);
			return input -> "pass";
		}, this.tasks, (p, overwrite, push) -> new PublishResult("/tmp/" + p.name(), false),
				new LoopPublishPolicy(false, "folder:" + this.tmp, mock(CandidateStore.class)), false);
		loop.runOnce();
	}

	/** The prompts of every step of every spec the loop handed to an invoker. */
	private static List<String> prompts(List<AgentSpec> specs) {
		return specs.stream().flatMap(spec -> spec.steps().stream()).map(step -> step.prompt()).toList();
	}

}
