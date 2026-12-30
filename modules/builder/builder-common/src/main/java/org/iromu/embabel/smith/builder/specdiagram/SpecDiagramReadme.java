/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.specdiagram;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Keeps the specification's graph in its README between two markers, so a refresh
 * replaces the diagram and nothing else: hand-written prose beside the markers survives
 * every publish, and a directory with no README at all gains the one the builder writes.
 *
 * @author Ivan Rodriguez
 */
public final class SpecDiagramReadme {

	static final String START = "<!-- spec-diagram:start -->";

	static final String END = "<!-- spec-diagram:end -->";

	private SpecDiagramReadme() {
	}

	/**
	 * The managed section: heading, the fenced mermaid block, and both markers.
	 * @param mermaid the rendered block, fences excluded
	 * @return the section exactly as it lands in a README
	 */
	public static String section(String mermaid) {
		return START + "\n\n## The specification as a graph\n\n```mermaid\n" + mermaid + "\n```\n\n" + END;
	}

	/**
	 * Refreshes the managed section of the directory's README, or writes the README when
	 * the directory has none.
	 * @param specDir the published specification directory
	 * @param specName the specification's name, the generated README's title
	 * @param mermaid the rendered block, fences excluded
	 * @throws IOException if the README could not be read or written
	 */
	public static void refreshOrCreate(Path specDir, String specName, String mermaid) throws IOException {
		Path readme = specDir.resolve("README.md");
		if (!Files.exists(readme)) {
			Files.writeString(readme, "# The " + specName + " specification\n\n" + section(mermaid) + "\n");
			return;
		}
		String text = Files.readString(readme);
		int start = text.indexOf(START);
		int end = text.indexOf(END);
		if (start >= 0 && end > start) {
			Files.writeString(readme, text.substring(0, start) + section(mermaid) + text.substring(end + END.length()));
			return;
		}
		Files.writeString(readme, (text.endsWith("\n") ? text : text + "\n") + "\n" + section(mermaid) + "\n");
	}

}
