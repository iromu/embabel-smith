/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.lifecycle;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import org.iromu.embabel.smith.common.model.ActionStepSpec;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.common.model.DynamicTypeDef;

/**
 * A deterministic content hash of an agent spec's load-bearing surface.
 *
 * @author Ivan Rodriguez
 */
public final class SpecContentHash {

	private SpecContentHash() {
	}

	public static String of(AgentSpec pack) {
		StringBuilder canonical = new StringBuilder();
		canonical.append("goal:")
			.append(pack.goal().name())
			.append('|')
			.append(pack.goal().outputTypeName())
			.append('\n');
		for (ActionStepSpec step : pack.steps()) {
			canonical.append("step:")
				.append(step.name())
				.append("|in:")
				.append(step.inputTypeNames())
				.append("|out:")
				.append(step.outputTypeName())
				.append("|tools:")
				.append(step.toolGroups())
				.append("|prompt:")
				.append(step.prompt())
				.append('\n');
		}
		for (DynamicTypeDef type : pack.types()) {
			canonical.append("type:").append(type.name()).append("|props:").append(type.ownProperties()).append('\n');
		}
		return sha256Hex(canonical.toString());
	}

	private static String sha256Hex(String value) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
			StringBuilder hex = new StringBuilder(bytes.length * 2);
			for (byte b : bytes) {
				hex.append(String.format("%02x", b));
			}
			return hex.toString();
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 unavailable", ex);
		}
	}

}
