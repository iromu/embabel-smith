/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.retrieval.gliner;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.gravitee.lab.gliner4j.schema.ClassificationLabel;
import org.iromu.embabel.smith.retrieval.scale.ScaleSpecLibrary;

/**
 * The POC 17 launcher: loads the GLiNER2 model and runs the three-method shadowing
 * benchmark.
 *
 * @author Ivan Rodriguez
 */
public final class GlinerRetrievalApp {

	private GlinerRetrievalApp() {
	}

	public static void main(String[] args) {
		System.out.println("=== POC 17: GLiNER2 transformer spec classification ===");

		GlinerModel model;
		try {
			model = GlinerModel.defaultModel();
		}
		catch (IllegalStateException ex) {
			System.out.println();
			System.out.println(ex.getMessage());
			System.exit(1);
			return;
		}

		System.out.println("Model bundle: " + model.modelDir());
		System.out.println("Shadowing scenario: " + ScaleSpecLibrary.benchmark().size()
				+ " targets x 2 candidate-set variants (matching + strict)");
		System.out.println();

		ShadowingRunner runner = new ShadowingRunner();
		// Load the classifier once with the full label set; each select() call overrides
		// with the target's candidate-set labels.
		List<ClassificationLabel> loadTimeLabels = GlinerSelector.labelsFor(ScaleSpecLibrary.full());

		Map<String, SpecSelector> methods = new LinkedHashMap<>();
		try (GlinerSelector gliner = GlinerSelector.fromModel(model, loadTimeLabels)) {
			methods.put("transformer (GLiNER2)", gliner);
			methods.put("lexical (word TF)", new LexicalSelector());
			methods.put("dense (feature hash)", new DenseSelector());

			System.out.println("-- Precision@1 per method, per candidate-set variant --");
			runner.printComparisonTable(methods);
		}

		System.out.println();
		System.out.println("matching = canonical + all near-duplicates (POC-12 comparable);");
		System.out.println("strict   = canonical + near-duplicates minus the near-exact duplicate.");
	}

}
