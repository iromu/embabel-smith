/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.improve;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.iromu.embabel.smith.builder.eval.EvalTask;
import org.iromu.embabel.smith.builder.eval.InvokerFactory;
import org.iromu.embabel.smith.builder.eval.PromptRewriter;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleStamper;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleState;
import org.iromu.embabel.smith.builder.lifecycle.SpecContentHash;
import org.iromu.embabel.smith.builder.publish.PublishResult;
import org.iromu.embabel.smith.builder.publish.Publisher;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.io.Yaml;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;

/**
 * One pass over a spec source: detect the specs that are failing or drifting, refine the
 * failing steps' prompts from their traces, gate the candidate, and publish the approved
 * ones back to the source with a lifecycle transition. Rationale:
 * docs/architecture/self-improvement-loop.md.
 *
 * @author Ivan Rodriguez
 */
public final class ImprovementLoop {

	private static final Logger log = LoggerFactory.getLogger(ImprovementLoop.class);

	private final SpecSource source;

	private final TraceWindowReader traceReader;

	private final Detector detector;

	private final Refiner refiner;

	private final GateChain gateChain;

	private final Publisher publisher;

	private final LoopPublishPolicy publishPolicy;

	private final boolean autoPublish;

	private final ApprovalQueue queue = new ApprovalQueue();

	private final InFlightSet inFlight = new InFlightSet();

	private final Map<String, Instant> lastProcessed = new ConcurrentHashMap<>();

	private final Map<String, GateResult> lastRejections = new ConcurrentHashMap<>();

	private final AtomicLong idCounter = new AtomicLong();

	private final AgentSpecReader specReader = new AgentSpecReader();

	private final LifecycleStamper stamper = new LifecycleStamper();

	public ImprovementLoop(SpecSource source, TraceStore traceStore, PromptRewriter rewriter,
			InvokerFactory invokerFactory, List<EvalTask> evalTasks, Publisher publisher,
			LoopPublishPolicy publishPolicy, boolean autoPublish) {
		this(source, new TraceWindowReader(traceStore), new Detector(), new Refiner(rewriter),
				new GateChain(invokerFactory, evalTasks), publisher, publishPolicy, autoPublish);
	}

	public ImprovementLoop(SpecSource source, TraceWindowReader traceReader, Detector detector, Refiner refiner,
			GateChain gateChain, Publisher publisher, LoopPublishPolicy publishPolicy, boolean autoPublish) {
		this.source = source;
		this.traceReader = traceReader;
		this.detector = detector;
		this.refiner = refiner;
		this.gateChain = gateChain;
		this.publisher = publisher;
		this.publishPolicy = publishPolicy;
		this.autoPublish = autoPublish;
	}

	/**
	 * The approval queue holding gated candidates awaiting a decision.
	 * @return the approval queue.
	 */
	public ApprovalQueue queue() {
		return this.queue;
	}

	/**
	 * The set of specs with an improvement currently in flight.
	 * @return the in-flight set.
	 */
	public InFlightSet inFlight() {
		return this.inFlight;
	}

	/**
	 * Runs one pass over the spec source.
	 * @return the gated candidates produced this pass: held in the queue when
	 * {@code autoPublish} is off, empty when they were auto-published.
	 */
	public List<PendingCandidate> runOnce() {
		return runOnce(null);
	}

	/**
	 * As {@link #runOnce()}, running every model call of the pass — the detection
	 * re-eval, the refinement, and the gate — through one named LLM.
	 * @param model the LLM the pass runs on, or empty for the configured default.
	 * @return the gated candidates produced this pass.
	 */
	public List<PendingCandidate> runOnce(String model) {
		List<PendingCandidate> produced = new ArrayList<>();
		ResolvedSpecSource resolved = this.source.resolve();
		for (ResolvedSpec resolvedSpec : resolved.specs()) {
			String spec = resolvedSpec.name();
			List<TraceRecord> window = this.traceReader.window(spec);
			if (window.isEmpty()) {
				continue;
			}
			TraceRecord latest = window.get(window.size() - 1);
			if (isCaughtUp(spec, latest.timestamp())) {
				continue; // idempotent: no traces newer than the watermark
			}
			AgentSpec current = readSpec(resolvedSpec.root());
			if (current == null) {
				continue;
			}
			LifecycleMetadata sidecar = readSidecar(resolvedSpec.root(), current);
			if (sidecar == null) {
				// Quarantined: the watermark is not advanced, so the next pass retries
				// once the sidecar is fixed — the skip happens before any eval spend.
				continue;
			}
			if (sidecar.state() == LifecycleState.RETIRED) {
				// Retired specs are excluded from automatic refinement; a human revives
				// one with an explicit rebuild.
				advanceWatermark(spec, latest);
				continue;
			}
			// At most one active improvement per spec — checked before any (re-)eval
			// spend, so an in-flight spec is skipped without spending eval budget.
			if (!this.inFlight.begin(spec)) {
				advanceWatermark(spec, latest);
				continue;
			}
			try {
				Detector.Result detection = detect(spec, current, sidecar, window, model);
				if (detection.regressed()) {
					sidecar = LifecycleTransitions.regressed(sidecar);
					writeSidecar(resolvedSpec.root(), sidecar);
				}
				// A degraded spec that regressed to retired in this pass is no longer
				// refined.
				if (!detection.queued() || sidecar.state() == LifecycleState.RETIRED) {
					advanceWatermark(spec, latest);
					continue;
				}
				Refiner.Refinement refinement = this.refiner.refine(current, detection.failureTraces(), model);
				if (refinement.changed()) {
					// Thread the triggering failures into the gate so, when the strict
					// re-eval cannot beat the (ceiling) baseline, the gate proves the
					// actual improvement by re-running the candidate on those inputs.
					GateResult gate = this.gateChain.gate(refinement.candidate(), sidecar.baselinePassRate(),
							failedInputs(detection.failureTraces()), model);
					if (gate.gated()) {
						PendingCandidate candidate = toCandidate(spec, refinement, gate, sidecar, detection);
						// A publish that could not persist (a git source with pushing
						// off) is not attempted: the candidate is held so the improvement
						// survives for a decision once the operator enables
						// embabel-smith.studio.loop.push.
						boolean publishNow = this.autoPublish && this.publishPolicy.canPublish();
						boolean held = this.queue.enqueue(candidate, publishNow, this::publishCandidate);
						if (held) {
							produced.add(candidate);
						}
					}
					else {
						this.lastRejections.put(spec, gate); // record the rejection with
																// its score
					}
				}
				advanceWatermark(spec, latest);
			}
			finally {
				this.inFlight.end(spec);
			}
		}
		return produced;
	}

	/**
	 * The most recent gate rejection for the spec, or null if none.
	 * @param spec the spec to look up
	 * @return the most recent gate rejection for the spec, or null if none.
	 */
	public GateResult lastRejection(String spec) {
		return this.lastRejections.get(spec);
	}

	private Detector.Result detect(String spec, AgentSpec current, LifecycleMetadata sidecar, List<TraceRecord> window,
			String model) {
		boolean regressable = sidecar.state() == LifecycleState.ACTIVE || sidecar.state() == LifecycleState.DEGRADED;
		boolean needsReeval = regressable || Detector.hasDrift(current, sidecar);
		Detector.ReevalHook hook = needsReeval ? (s) -> this.gateChain.reeval(current, model) : null;
		return this.detector.detect(spec, current, sidecar, window, hook);
	}

	private PendingCandidate toCandidate(String spec, Refiner.Refinement refinement, GateResult gate,
			LifecycleMetadata sidecar, Detector.Result detection) {
		LifecycleState state = LifecycleTransitions.onPublished(sidecar.state());
		LifecycleMetadata proposed = LifecycleTransitions.sidecarFor(refinement.candidate(), gate.score(), state);
		String diff = "rewrote prompts of: " + String.join(", ", refinement.changedSteps());
		return new PendingCandidate(nextId(spec), spec, refinement.candidate(), proposed, gate.score(),
				sidecar.baselinePassRate(), gate.scan(), detection.failureTraces(), diff);
	}

	/**
	 * The triggering failures as gate inputs: each with the failed input and the
	 * (possibly truncated) output excerpt the runtime recorded, so the gate can require
	 * an output that is both non-blank and different from the recorded failure. Distinct,
	 * non-blank inputs only.
	 * @param failureTraces the triggering failure traces
	 * @return the triggering failures as gate inputs.
	 */
	private static List<GateChain.FailedInput> failedInputs(List<TraceRecord> failureTraces) {
		return failureTraces.stream()
			.filter((t) -> t.input() != null && !t.input().isBlank())
			.map((t) -> new GateChain.FailedInput(t.input(), t.outputExcerpt()))
			.distinct()
			.toList();
	}

	private PublishResult publishCandidate(PendingCandidate candidate) {
		try {
			// push comes from embabel-smith.studio.loop.push (default off); a git source
			// that
			// cannot be pushed is refused rather than committed into the deleted clone.
			return this.publishPolicy.publish(this.publisher, candidate);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot publish candidate for " + candidate.spec(), ex);
		}
	}

	private String nextId(String spec) {
		return spec + "-" + this.idCounter.incrementAndGet();
	}

	private AgentSpec readSpec(Path root) {
		try {
			return this.specReader.read(root);
		}
		catch (IOException ex) {
			return null;
		}
	}

	/**
	 * The spec's lifecycle sidecar, or a fresh {@code incubating} sidecar (at the current
	 * content hash, no baseline) when the spec has none, or null when the spec has one
	 * that cannot be read: a corrupt sidecar is quarantined, never replaced by a
	 * fabricated baseline, because the fabricated state would be published back over the
	 * real one.
	 * @param root the spec's root directory
	 * @param current the spec's current content
	 * @return the spec's lifecycle sidecar, or null where one exists but cannot be read.
	 */
	private LifecycleMetadata readSidecar(Path root, AgentSpec current) {
		Path sidecar = root.resolve("lifecycle.yml");
		if (Files.isRegularFile(sidecar)) {
			try {
				return Yaml.mapper().readValue(Files.readString(sidecar), LifecycleMetadata.class);
			}
			catch (IOException | JacksonException ex) {
				// Jackson 3 parse failures are unchecked, so the catch names both the
				// file-read and the parse failure: either one quarantines the spec.
				log.warn("lifecycle sidecar could not be read, the spec is quarantined this pass: {}", sidecar, ex);
				return null;
			}
		}
		return new LifecycleMetadata(SpecContentHash.of(current), 0.0, LifecycleState.INCUBATING,
				Instant.now().toString());
	}

	private void writeSidecar(Path root, LifecycleMetadata metadata) {
		try {
			this.stamper.write(root, metadata);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot write lifecycle sidecar for " + root, ex);
		}
	}

	private boolean isCaughtUp(String spec, Instant latest) {
		Instant last = this.lastProcessed.get(spec);
		return last != null && !last.isBefore(latest);
	}

	private void advanceWatermark(String spec, TraceRecord latest) {
		this.lastProcessed.put(spec, latest.timestamp());
	}

}
