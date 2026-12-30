/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.nio.file.Path;
import java.util.List;

import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.io.Yaml;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BH-21 regression: a references entry the deserializer accepts without a kind keeps
 * every field it carries through a write-and-read cycle, while the bare-name and
 * full-declaration forms keep their own shapes.
 *
 * @author Ivan Rodriguez
 */
class ReferenceSpecMixedFormTest {

	private final ObjectMapper yaml = Yaml.mapper();

	// The deserializer accepts name, path, scripts and unfolding without a kind; the
	// serializer used to write such an entry back as its bare name, dropping every field.
	@Test
	void preservesAReferenceObjectThatCarriesFieldsWithoutAKind() throws Exception {
		ReferenceSpec mixed = new ReferenceSpec("domain-guide", null, "references", true, false);

		assertThat(roundTrip(mixed)).containsExactly(mixed);
	}

	@Test
	void keepsTheBareNameFormABareName() throws Exception {
		ReferenceSpec bare = ReferenceSpec.of("domain-guide");

		String written = this.yaml.writeValueAsString(bare);

		assertThat(written.trim()).doesNotContain(":");
		assertThat(this.yaml.readValue(written, ReferenceSpec.class)).isEqualTo(bare);
	}

	@Test
	void keepsAFullDeclarationRoundTripping() throws Exception {
		ReferenceSpec full = new ReferenceSpec("domain-guide", "document", "references", true, false);

		assertThat(roundTrip(full)).containsExactly(full);
	}

	// The write-and-read cycle the bug hunt reproduced: the step file keeps the mixed
	// object's fields and the bare-name control's shape through a real write.
	@Test
	void preservesTheMixedFormThroughAStepWriteAndRead(@TempDir Path dir) throws Exception {
		ReferenceSpec mixed = new ReferenceSpec("domain-guide", null, "references", true, false);
		List<ReferenceSpec> references = List.of(mixed, ReferenceSpec.of("style"));
		AgentSpec sample = SampleAgentSpecs.singleStep();
		ActionStepSpec say = sample.steps().get(0);
		ActionStepSpec withReferences = new ActionStepSpec(say.stepType(), say.name(), say.description(),
				say.inputTypeNames(), say.outputTypeName(), say.prompt(), say.pre(), say.post(), say.cost(),
				say.value(), say.canRerun(), say.nullable(), say.toolGroups(), references);
		AgentSpec spec = new AgentSpec(sample.manifest(), sample.goal(), sample.presentation(), List.of(withReferences),
				sample.types());

		new AgentSpecWriter().write(spec, dir);
		AgentSpec read = new AgentSpecReader().read(dir);

		assertThat(read.step("say").references()).containsExactly(mixed, ReferenceSpec.of("style"));
	}

	private ReferenceSpec[] roundTrip(ReferenceSpec entry) throws Exception {
		String written = this.yaml.writeValueAsString(new ReferenceSpec[] { entry });
		return this.yaml.readValue(written, ReferenceSpec[].class);
	}

}
