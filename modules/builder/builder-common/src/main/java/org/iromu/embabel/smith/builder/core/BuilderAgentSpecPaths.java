/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.nio.file.Path;

import org.iromu.embabel.smith.specformat.io.SpecFolders;

// specs/ stays out of prompts/: prompts/ holds the improvement loop's referee, specs/ the surface it may edit — ScorerPromptBoundaryTest guards that boundary.
public final class BuilderAgentSpecPaths {

	/**
	 * The resource path the builder specs live below.
	 */
	public static final String ROOT = "specs";

	private BuilderAgentSpecPaths() {
	}

	public static Path directory(String specName) {
		return SpecFolders.classpath(ROOT + "/" + specName);
	}

	/**
	 * The directory holding every builder spec.
	 * @return the spec root, for a caller that walks all six rather than naming one
	 */
	public static Path root() {
		return SpecFolders.classpath(ROOT);
	}

}
