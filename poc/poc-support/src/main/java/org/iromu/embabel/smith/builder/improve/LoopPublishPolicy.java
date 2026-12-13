/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.improve;

import java.io.IOException;

import org.iromu.embabel.smith.builder.publish.PublishResult;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.publish.Publisher;

// A git: improve source with pushing off cannot be published: GitPublisher commits inside a
// temporary clone that close() deletes.
public final class LoopPublishPolicy {

	/**
	 * The studio setting that decides whether the loop pushes a published candidate. Not
	 * runtime-toggleable: pushing is the credential-and-intent decision.
	 */
	public static final String PUSH_SETTING = "embabel-smith.studio.loop.push";

	private final boolean push;

	private final boolean gitSource;

	private final CandidateStore packStore;

	/**
	 * Creates the policy for one improve source.
	 * @param push whether a published candidate is pushed to the remote — the configured
	 * value of {@code embabel-smith.studio.loop.push}
	 * @param improveSourceUri the configured improve-source URI, or empty when no source
	 * is configured (then there is no git target to refuse)
	 * @param packStore the store a published candidate is recorded in; it records nothing
	 * while no database is bound
	 */
	public LoopPublishPolicy(boolean push, String improveSourceUri, CandidateStore packStore) {
		this.push = push;
		this.gitSource = (improveSourceUri != null && !improveSourceUri.isBlank())
				&& PublishTarget.parse(improveSourceUri).type() == PublishTarget.Type.GIT;
		this.packStore = packStore;
	}

	/**
	 * Whether pushing to the remote is enabled.
	 * @return whether pushing to the remote is enabled.
	 */
	public boolean push() {
		return this.push;
	}

	/**
	 * Whether a publish made now would actually persist: always true for a folder source,
	 * and true for a git source only when pushing is enabled.
	 * @return whether a publish made now would persist.
	 */
	public boolean canPublish() {
		return !this.gitSource || this.push;
	}

	/**
	 * Publishes a candidate under this policy, with the loop's existing forced
	 * {@code overwrite}, and records the pack that was written in the studio store at the
	 * version it carries.
	 * @param publisher the publisher writing to the improve source
	 * @param candidate the approved candidate to publish
	 * @return the publish result
	 * @throws LoopPushDisabledException when the source is git and pushing is disabled
	 * @throws IOException when the publish itself fails
	 */
	public PublishResult publish(Publisher publisher, PendingCandidate candidate) throws IOException {
		if (!canPublish()) {
			throw new LoopPushDisabledException("Candidate for '" + candidate.spec()
					+ "' was not published: the improve " + "source is a git repository and " + PUSH_SETTING
					+ " is off, so the commit would live only in the "
					+ "publisher's temporary clone and be deleted with it. Set " + PUSH_SETTING
					+ "=true to let the loop push, or point the improve source at a folder: source. The candidate stays "
					+ "pending.");
		}
		// overwrite stays forced as it always was; only push is now a configured value.
		boolean overwrite = true;
		PublishResult result = publisher.publish(candidate.candidate(), candidate.proposedLifecycle(), overwrite,
				this.push);
		// Recorded after the write, so a publish that failed leaves no row. The pack
		// saved
		// is the one just handed to the publisher, so the destination and the row cannot
		// report success at two different versions.
		this.packStore.save(candidate.candidate());
		return result;
	}

}
