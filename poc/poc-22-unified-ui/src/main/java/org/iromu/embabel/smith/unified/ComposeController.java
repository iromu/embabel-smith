/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.iromu.embabel.smith.common.model.ActionStepSpec;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.common.model.DynamicTypeDef;
import org.iromu.embabel.smith.composer.CompositeExporter;
import org.iromu.embabel.smith.composer.CompositionCanvas;
import org.iromu.embabel.smith.composer.SpecNode;
import org.iromu.embabel.smith.unified.dto.CanvasRequest;
import org.iromu.embabel.smith.unified.dto.CanvasResponse;
import org.iromu.embabel.smith.unified.dto.ComposeRequest;
import org.iromu.embabel.smith.unified.dto.ComposeResponse;
import org.iromu.embabel.smith.unified.dto.Edge;
import org.iromu.embabel.smith.unified.dto.GoalInfo;
import org.iromu.embabel.smith.unified.dto.SpecInfo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Compose pane (POC 22): the spec palette, the type-checked canvas, and the composite
 * export. Every endpoint delegates to POC 14's proven composer model
 * ({@link CompositionCanvas} / {@link CompositeExporter}), so the browser's "snap" (edge
 * type-check), chain, and composite export are the same logic the offline POC proves.
 * Fully offline — no model endpoint.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class ComposeController {

	private final SpecCatalog catalog;

	private final CompositeExporter exporter = new CompositeExporter();

	private final Path outDir;

	public ComposeController(SpecCatalog catalog,
			@Value("${builder.compose-output-dir:target/composed-ui}") Path outDir) {
		this.catalog = catalog;
		this.outDir = outDir;
	}

	/**
	 * The palette: every available spec with its external inputs and output type.
	 * @return the palette of available specs.
	 */
	@GetMapping("/api/specs")
	public List<SpecInfo> specs() {
		return this.catalog.all()
			.values()
			.stream()
			.map((node) -> new SpecInfo(node.id(), new ArrayList<>(node.externalInputTypes()), node.outputType()))
			.toList();
	}

	/**
	 * Validates a canvas: returns whether it is a valid chain, the issues, and the
	 * composed chain.
	 * @param request the canvas request (spec names + edges).
	 * @return the validation result (valid flag, issues, composed chain).
	 */
	@PostMapping("/api/canvas")
	public CanvasResponse canvas(@RequestBody CanvasRequest request) {
		CompositionCanvas canvas = buildCanvas(request.nodes(), request.edges());
		List<String> issues = canvas.validate();
		List<String> chain = issues.isEmpty() ? canvas.chain().stream().map(SpecNode::id).toList() : List.of();
		return new CanvasResponse(issues.isEmpty(), issues, chain);
	}

	/**
	 * Exports a valid canvas as a composite agent spec and reports its shape.
	 * @param request the compose request (spec names + edges + composite name).
	 * @return the compose response (exported directory + composite shape, or the issues).
	 */
	@PostMapping("/api/compose")
	public ComposeResponse compose(@RequestBody ComposeRequest request) throws IOException {
		CompositionCanvas canvas = buildCanvas(request.nodes(), request.edges());
		List<String> issues = canvas.validate();
		if (!issues.isEmpty()) {
			return new ComposeResponse(null, null, List.of(), List.of(), issues);
		}
		String name = (request.name() == null || request.name().isBlank()) ? "compose-composite" : request.name();
		AgentSpec composite = this.exporter.buildComposite(name, canvas);
		Path dir = this.exporter.export(name, canvas, this.outDir);
		return new ComposeResponse(dir.toString(),
				new GoalInfo(composite.goal().name(), composite.goal().outputTypeName(), composite.goal().isExported()),
				composite.steps().stream().map(ActionStepSpec::name).toList(),
				composite.types().stream().map(DynamicTypeDef::name).toList(), List.of());
	}

	/**
	 * Builds a canvas from spec names + edges; unknown specs / dangling edges are
	 * dropped.
	 * @param nodeNames the spec names to place on the canvas.
	 * @param edges the edges connecting the specs.
	 * @return the built composition canvas.
	 */
	private CompositionCanvas buildCanvas(List<String> nodeNames, List<Edge> edges) {
		CompositionCanvas canvas = new CompositionCanvas();
		Set<String> added = new LinkedHashSet<>();
		if (nodeNames != null) {
			for (String name : nodeNames) {
				SpecNode node = this.catalog.get(name);
				if (node != null && added.add(name)) {
					canvas.addSpec(node);
				}
			}
		}
		if (edges != null) {
			for (Edge edge : edges) {
				if (added.contains(edge.from()) && added.contains(edge.to())) {
					canvas.connect(edge.from(), edge.to());
				}
			}
		}
		return canvas;
	}

}
