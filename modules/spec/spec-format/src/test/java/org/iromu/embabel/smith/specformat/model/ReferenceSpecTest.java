/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import org.iromu.embabel.smith.specformat.io.Yaml;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReferenceSpecTest {

	@Test
	void readsADeclarationObjectThatNamesNoKind() throws Exception {
		// kind is the key the object form may omit: the entry then asks for a reference
		// the pack carries rather than declaring one, the name form's meaning in the
		// object's clothes.
		ReferenceSpec[] entries = Yaml.mapper().readValue("- name: domain-guide\n", ReferenceSpec[].class);

		assertThat(entries).containsExactly(new ReferenceSpec("domain-guide", null, null, null, null));
	}

	@Test
	void refusesADeclarationWhoseKindIsNotAString() {
		assertThatThrownBy(() -> Yaml.mapper().readValue("- name: domain-guide\n  kind: 42\n", ReferenceSpec[].class))
			.hasMessageContaining("'kind'");
	}

}
