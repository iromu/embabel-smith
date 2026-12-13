/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.nio.file.Path;

import org.iromu.embabel.smith.specformat.io.SpecFolders;

// specs/ stays out of prompts/: prompts/ holds the improvement loop's referee, specs/ the surface it may edit — ScorerPromptBoundaryTest guards that boundary.
public final class BuilderPackPaths {

	/**
	 * The resource path the builder packs live below.
	 */
	public static final String ROOT = "specs";

	private BuilderPackPaths() {
	}

	public static Path directory(String packName) {
		return SpecFolders.classpath(ROOT + "/" + packName);
	}

	/**
	 * The directory holding every builder pack.
	 * @return the pack root, for a caller that walks all six rather than naming one
	 */
	public static Path root() {
		return SpecFolders.classpath(ROOT);
	}

}
