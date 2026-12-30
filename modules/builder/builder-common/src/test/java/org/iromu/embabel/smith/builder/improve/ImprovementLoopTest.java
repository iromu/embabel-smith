/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.improve;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.builder.eval.EvalTask;
import org.iromu.embabel.smith.builder.eval.InvokerFactory;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleStamper;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleState;
import org.iromu.embabel.smith.builder.publish.FolderPublisher;
import org.iromu.embabel.smith.builder.publish.PublishResult;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.publish.Publishable;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.io.Yaml;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.FolderSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.iromu.embabel.smith.trace.TraceStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ImprovementLoopTest {

	@TempDir
	Path tmp;

	private final AgentSpecWriter writer = new AgentSpecWriter();

	private final InvokerFactory passingInvoker = spec -> input -> "pass";

	private final List<EvalTask> tasks = List.of(new EvalTask("t", "in", "pass"));

	private SpecSource source(AgentSpec spec) throws IOException {
		Path root = tmp.resolve("source");
		writer.write(spec, root.resolve(spec.name()));
		return new FolderSpecSource("folder:" + root, root);
	}

	private TraceStore store() {
		return new InMemoryTraceStore();
	}

	/** A store that records nothing — these tests are about the publish, not the row. */
	private CandidateStore unusedStore() {
		return mock(CandidateStore.class);
	}

	/** The policy for a folder improve source — the loop's common case. */
	private LoopPublishPolicy folderPolicy(boolean push) {
		return folderPolicy(push, unusedStore());
	}

	private LoopPublishPolicy folderPolicy(boolean push, CandidateStore specStore) {
		return new LoopPublishPolicy(push, "folder:" + this.tmp.resolve("source"), specStore);
	}

	/** The policy for a git improve source, whose commit needs a push to survive. */
	private LoopPublishPolicy gitPolicy(boolean push) {
		return new LoopPublishPolicy(push, "git:https://example.com/iromu/published-specs.git", unusedStore());
	}

	private ImprovementLoop loop(SpecSource source, TraceStore store, List<Publishable> published,
			boolean autoPublish) {
		return loop(source, store, published, autoPublish, folderPolicy(false));
	}

	private ImprovementLoop loop(SpecSource source, TraceStore store, List<Publishable> published, boolean autoPublish,
			LoopPublishPolicy publishPolicy) {
		return new ImprovementLoop(source, store, (current, feedback) -> current + " [revised]", passingInvoker, tasks,
				(p, overwrite, push) -> {
					published.add(p);
					return new PublishResult("/tmp/" + p.name(), push);
				}, publishPolicy, autoPublish);
	}

	/** A loop whose publisher records the push flag it was called with. */
	private ImprovementLoop pushRecordingLoop(SpecSource source, TraceStore store, boolean[] push,
			LoopPublishPolicy publishPolicy) {
		return new ImprovementLoop(source, store, (current, feedback) -> current + " [revised]", passingInvoker, tasks,
				(p, overwrite, pushFlag) -> {
					push[0] = pushFlag;
					return new PublishResult("/tmp/" + p.name(), pushFlag);
				}, publishPolicy, true); // auto-publish, so the publish happens in the
											// pass
	}

	@Test
	void failingWindowProducesGatedCandidate() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s1", "completed", "ok"),
				TestFixtures.step("s2", "failed", "bad")));

		List<Publishable> published = new ArrayList<>();
		ImprovementLoop loop = loop(source(spec), store, published, false); // hold mode

		List<PendingCandidate> produced = loop.runOnce();

		assertThat(produced).hasSize(1);
		assertThat(loop.queue().size()).isEqualTo(1);
		assertThat(published).isEmpty(); // held, not published
		PendingCandidate candidate = produced.get(0);
		assertThat(candidate.spec()).isEqualTo("extract");
		assertThat(candidate.candidate().step("s2").prompt()).contains("[revised]");
		assertThat(candidate.candidate().step("s1").prompt()).isEqualTo(spec.step("s1").prompt());
		assertThat(candidate.proposedLifecycle().state()).isEqualTo(LifecycleState.ACTIVE);
	}

	@Test
	void cleanWindowPublishesNothing() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		TraceStore store = store();
		store.append(TestFixtures.okTrace("r1", "extract", "input", TestFixtures.step("s1", "completed", "ok"),
				TestFixtures.step("s2", "completed", "ok")));

		List<Publishable> published = new ArrayList<>();
		ImprovementLoop loop = loop(source(spec), store, published, false);

		List<PendingCandidate> produced = loop.runOnce();

		assertThat(produced).isEmpty();
		assertThat(loop.queue().size()).isZero();
		assertThat(published).isEmpty();
	}

	@Test
	void secondRunOverUnchangedTracesPublishesNothing() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad")));

		List<Publishable> published = new ArrayList<>();
		ImprovementLoop loop = loop(source(spec), store, published, true); // auto-publish

		loop.runOnce();
		assertThat(published).hasSize(1); // run 1 published the improvement

		loop.runOnce();
		assertThat(published).hasSize(1); // run 2 is idempotent: nothing new
	}

	@Test
	void autoPublishPublishesImmediately() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad")));

		List<Publishable> published = new ArrayList<>();
		ImprovementLoop loop = loop(source(spec), store, published, true); // auto-publish

		List<PendingCandidate> produced = loop.runOnce();

		assertThat(produced).isEmpty(); // auto-published, not held
		assertThat(loop.queue().size()).isZero();
		assertThat(published).hasSize(1);
	}

	@Test
	void publishDoesNotPushByDefault() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad")));

		boolean[] push = { false };
		// embabel-smith.studio.loop.push unset (the shipped default) -> the publisher is
		// told not
		// to push.
		ImprovementLoop loop = pushRecordingLoop(source(spec), store, push, folderPolicy(false));

		loop.runOnce();

		assertThat(push[0]).isFalse();
	}

	@Test
	void publishPushesOnlyWhenPushingIsEnabled() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad")));

		boolean[] push = { false };
		ImprovementLoop loop = pushRecordingLoop(source(spec), store, push, folderPolicy(true));

		loop.runOnce();

		assertThat(push[0]).isTrue();
	}

	@Test
	void aGitSourceWithPushingEnabledIsPublishedWithPush() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad")));

		boolean[] push = { false };
		List<Publishable> published = new ArrayList<>();
		ImprovementLoop loop = new ImprovementLoop(source(spec), store, (current, feedback) -> current + " [revised]",
				passingInvoker, tasks, (p, overwrite, pushFlag) -> {
					push[0] = pushFlag;
					published.add(p);
					return new PublishResult("/tmp/" + p.name(), pushFlag);
				}, gitPolicy(true), true); // auto-publish

		loop.runOnce();

		assertThat(published).hasSize(1);
		assertThat(push[0]).isTrue(); // an operator who opted in gets the push
	}

	@Test
	void aGitSourceWithPushingOffIsNotPublishedAndTheCandidateStaysPending() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad")));

		List<Publishable> published = new ArrayList<>();
		ImprovementLoop loop = loop(source(spec), store, published, true, gitPolicy(false));

		List<PendingCandidate> produced = loop.runOnce();

		assertThat(published).isEmpty(); // the doomed publish is never attempted
		assertThat(produced).extracting(PendingCandidate::spec).containsExactly("extract");
		assertThat(loop.queue().pending()).extracting(PendingCandidate::spec).containsExactly("extract");
	}

	@Test
	void aFolderSourcePublishesWithPushingOff() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad")));

		List<Publishable> published = new ArrayList<>();
		ImprovementLoop loop = loop(source(spec), store, published, true, folderPolicy(false));

		List<PendingCandidate> produced = loop.runOnce();

		assertThat(published).hasSize(1); // a local write is already durable
		assertThat(produced).isEmpty();
		assertThat(loop.queue().size()).isZero();
	}

	@Test
	void inFlightSpecIsSkipped() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		Path root = tmp.resolve("source");
		writer.write(spec, root.resolve("extract"));
		new LifecycleStamper().write(root.resolve("extract"), TestFixtures.sidecar(spec, 0.5, LifecycleState.ACTIVE));
		SpecSource source = new FolderSpecSource("folder:" + root, root);

		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad")));

		List<Publishable> published = new ArrayList<>();
		List<AgentSpec> invoked = new ArrayList<>();
		ImprovementLoop loop = new ImprovementLoop(source, store, (current, feedback) -> current + " [revised]", p -> {
			invoked.add(p);
			return input -> "pass";
		}, tasks, (p, overwrite, push) -> {
			published.add(p);
			return new PublishResult("/tmp/" + p.name(), false);
		}, folderPolicy(false), true);
		loop.inFlight().begin("extract"); // simulate a concurrent iteration already
											// improving it

		loop.runOnce();

		assertThat(published).isEmpty(); // skipped: the spec was already in flight
		assertThat(invoked).isEmpty(); // skipped before detect: no eval budget was spent
	}

	@Test
	void rejectedCandidateIsRecordedWithItsScore() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s1", "completed", "ok"),
				TestFixtures.step("s2", "failed", "bad")));

		List<Publishable> published = new ArrayList<>();
		// The failing invoker scores 0.0 and the fresh incubating sidecar's baseline is
		// 0.0, so
		// 0.0 does not strictly beat 0.0 and the candidate is rejected at the baseline
		// stage.
		ImprovementLoop loop = new ImprovementLoop(source(spec), store, (current, feedback) -> current + " [revised]",
				p -> input -> "fail", tasks, (p, overwrite, push) -> {
					published.add(p);
					return new PublishResult("/tmp/" + p.name(), false);
				}, folderPolicy(false), true);

		loop.runOnce();

		assertThat(published).isEmpty();
		GateResult rejection = loop.lastRejection("extract");
		assertThat(rejection).isNotNull();
		assertThat(rejection.stage()).isEqualTo("baseline");
		assertThat(rejection.score()).isEqualTo(0.0);
	}

	@Test
	void contentDriftTriggersLiveReeval() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		Path root = tmp.resolve("source");
		writer.write(spec, root.resolve("extract"));
		// A drifted sidecar: its recorded hash does not match the current spec's content.
		new LifecycleStamper().write(root.resolve("extract"),
				new LifecycleMetadata("some-other-hash", 0.0, LifecycleState.INCUBATING, "t"));
		SpecSource source = new FolderSpecSource("folder:" + root, root);

		TraceStore store = store();
		store.append(TestFixtures.okTrace("r1", "extract", "input", TestFixtures.step("s2", "completed", "ok")));

		List<Publishable> published = new ArrayList<>();
		List<AgentSpec> invoked = new ArrayList<>();
		ImprovementLoop loop = new ImprovementLoop(source, store, (current, feedback) -> current + " [revised]", p -> {
			invoked.add(p);
			return input -> "pass";
		}, tasks, (p, overwrite, push) -> {
			published.add(p);
			return new PublishResult("/tmp/" + p.name(), false);
		}, folderPolicy(false), true);

		loop.runOnce();

		assertThat(invoked).isNotEmpty(); // drift forces a live re-eval even for a
											// non-regressable spec
	}

	@Test
	void activeSpecBelowBaselineDegradesInPass() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		Path root = tmp.resolve("source");
		writer.write(spec, root.resolve("extract"));
		new LifecycleStamper().write(root.resolve("extract"), TestFixtures.sidecar(spec, 0.9, LifecycleState.ACTIVE));
		SpecSource source = new FolderSpecSource("folder:" + root, root);

		TraceStore store = store();
		store.append(TestFixtures.okTrace("r1", "extract", "input", TestFixtures.step("s2", "completed", "ok")));

		List<Publishable> published = new ArrayList<>();
		ImprovementLoop loop = new ImprovementLoop(source, store, (current, feedback) -> current + " [revised]",
				p -> input -> "fail", // scores 0.0, below the 0.9 baseline
				tasks, (p, overwrite, push) -> {
					published.add(p);
					return new PublishResult("/tmp/" + p.name(), false);
				}, folderPolicy(false), true);

		loop.runOnce();

		LifecycleMetadata lifecycle = Yaml.mapper()
			.readValue(Files.readString(root.resolve("extract").resolve("lifecycle.yml")), LifecycleMetadata.class);
		assertThat(lifecycle.state()).isEqualTo(LifecycleState.DEGRADED);
		assertThat(published).isEmpty();
	}

	@Test
	void unreadableSidecarQuarantinesTheSpecInsteadOfFabricatingABaseline() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		Path root = tmp.resolve("source");
		writer.write(spec, root.resolve("extract"));
		String corrupt = "not a sidecar mapping";
		Files.writeString(root.resolve("extract").resolve("lifecycle.yml"), corrupt);
		SpecSource source = new FolderSpecSource("folder:" + root, root);

		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad")));

		boolean[] refined = { false };
		List<Publishable> published = new ArrayList<>();
		ImprovementLoop loop = new ImprovementLoop(source, store, (current, feedback) -> {
			refined[0] = true;
			return current + " [revised]";
		}, passingInvoker, tasks, (p, overwrite, push) -> {
			published.add(p);
			return new PublishResult("/tmp/" + p.name(), false);
		}, folderPolicy(false), true);

		List<PendingCandidate> produced = loop.runOnce();

		assertThat(produced).isEmpty(); // quarantined: no candidate is fabricated
		assertThat(published).isEmpty();
		assertThat(refined[0]).isFalse(); // skipped before refine: no eval budget was
											// spent
		// The corrupt sidecar is left for the operator to fix, not overwritten with a
		// fabricated baseline.
		assertThat(Files.readString(root.resolve("extract").resolve("lifecycle.yml"))).isEqualTo(corrupt);
	}

	@Test
	void retiredSpecIsNotRefined() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		Path root = tmp.resolve("source");
		writer.write(spec, root.resolve("extract"));
		// The spec is retired: its sidecar records the RETIRED state at a sub-baseline
		// pass-rate,
		// so the (passing) re-eval would beat the baseline if the loop were to refine it.
		new LifecycleStamper().write(root.resolve("extract"), TestFixtures.sidecar(spec, 0.5, LifecycleState.RETIRED));
		SpecSource source = new FolderSpecSource("folder:" + root, root);

		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad")));

		List<Publishable> published = new ArrayList<>();
		ImprovementLoop loop = loop(source, store, published, true); // auto-publish

		List<PendingCandidate> produced = loop.runOnce();

		assertThat(produced).isEmpty();
		assertThat(loop.queue().size()).isZero();
		assertThat(published).isEmpty(); // retired specs are excluded from automatic
											// refinement
	}

	@Test
	void degradedSpecThatRetiresInPassIsNotRefined() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		Path root = tmp.resolve("source");
		writer.write(spec, root.resolve("extract"));
		// A degraded spec with a high baseline; the failing invoker scores below it.
		new LifecycleStamper().write(root.resolve("extract"), TestFixtures.sidecar(spec, 0.9, LifecycleState.DEGRADED));
		SpecSource source = new FolderSpecSource("folder:" + root, root);

		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s1", "completed", "ok"),
				TestFixtures.step("s2", "failed", "bad")));

		boolean[] refined = { false };
		List<Publishable> published = new ArrayList<>();
		// The failing invoker scores 0.0 on the "pass" task (below the 0.9 baseline), so
		// the degraded spec retires; the recording rewriter proves the refiner is never
		// reached.
		ImprovementLoop loop = new ImprovementLoop(source, store, (current, feedback) -> {
			refined[0] = true;
			return current + " [revised]";
		}, p -> input -> "fail", tasks, (p, overwrite, push) -> {
			published.add(p);
			return new PublishResult("/tmp/" + p.name(), false);
		}, folderPolicy(false), true);

		loop.runOnce();

		assertThat(refined[0]).isFalse(); // the just-retired spec was not refined
		assertThat(published).isEmpty();
		LifecycleMetadata lifecycle = Yaml.mapper()
			.readValue(Files.readString(root.resolve("extract").resolve("lifecycle.yml")), LifecycleMetadata.class);
		assertThat(lifecycle.state()).isEqualTo(LifecycleState.RETIRED);
	}

	/**
	 * A loop publish leaves a versioned row (change: publish-keeps-versions, tasks 2.4
	 * and 3.3). The destination is a real folder publisher so the row and the written
	 * spec can be compared, and the store is a mock so the write itself is observed.
	 */
	@Test
	void aLoopPublishLeavesARowAtTheCandidateVersion() throws IOException {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2"); // version 1.0.0
		Path destination = this.tmp.resolve("published");
		TraceStore store = store();
		store.append(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad")));

		CandidateStore specStore = mock(CandidateStore.class);
		ImprovementLoop loop = new ImprovementLoop(source(spec), store, (current, feedback) -> current + " [revised]",
				passingInvoker, tasks, new FolderPublisher(PublishTarget.parse("folder:" + destination)),
				folderPolicy(false, specStore), true); // auto-publish, so the publish
														// happens in the pass

		loop.runOnce();

		ArgumentCaptor<AgentSpec> saved = ArgumentCaptor.forClass(AgentSpec.class);
		verify(specStore).save(saved.capture());
		// Mutation "increment removed": the candidate would be the baseline's 1.0.0 and
		// this would fail. Mutation "save-out removed": the verify above never happens.
		assertThat(saved.getValue().name()).isEqualTo("extract");
		assertThat(saved.getValue().version()).isEqualTo("1.0.1");

		// The folder and the row are the same spec at the same version — the folder is
		// named by the spec alone, so the version has to agree rather than be inferred.
		AgentSpec written = new AgentSpecReader().read(destination.resolve("extract"));
		assertThat(written.version()).isEqualTo(saved.getValue().version());
		assertThat(written.step("s2").prompt()).isEqualTo(saved.getValue().step("s2").prompt());
	}

}
