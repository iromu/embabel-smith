/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

class EmbabelSmithPropertiesTest {

	@Test
	void aCommaSeparatedSettingBindsToTheSourceList() {
		var source = new MapConfigurationPropertySource(Map.of("embabel-smith.source", "folder:/a, folder:/b"));
		EmbabelSmithProperties bound = new Binder(source).bind("embabel-smith", EmbabelSmithProperties.class)
			.orElseThrow(() -> new AssertionError("the record did not bind"));
		assertThat(bound.sources()).containsExactly("folder:/a", "folder:/b");
		assertThat(bound.sourceOr("fallback")).isEqualTo("folder:/a");
	}

	@Test
	void aStatedLayoutBindsAndABlankOneLeavesTheReaderOnTheFallback() {
		var source = new MapConfigurationPropertySource(Map.of("embabel-smith.layout", " chat "));
		EmbabelSmithProperties bound = new Binder(source).bind("embabel-smith", EmbabelSmithProperties.class)
			.orElseThrow(() -> new AssertionError("the record did not bind"));
		assertThat(bound.layoutOr("chat")).isEqualTo("chat");
		assertThat(new EmbabelSmithProperties(null, null, null, null, null).layoutOr("chat")).isEqualTo("chat");
		assertThat(new EmbabelSmithProperties(null, null, null, "  ", null).layoutOr("chat")).isEqualTo("chat");
	}

	@Test
	void sourcesAreTrimmedAndOrderedAndBlanksAreDropped() {
		assertThat(
				new EmbabelSmithProperties(List.of(" folder:/a ", "", "folder:/b"), null, null, null, null).sources())
			.containsExactly("folder:/a", "folder:/b");
	}

	@Test
	void blankAndMissingSourcesLeaveTheFirstReaderOnTheFallback() {
		assertThat(new EmbabelSmithProperties(null, null, null, null, null).sources()).isEmpty();
		assertThat(new EmbabelSmithProperties(null, null, null, null, null).sourceOr("fallback")).isEqualTo("fallback");
		assertThat(new EmbabelSmithProperties(List.of(" ", ""), null, null, null, null).sourceOr("fallback"))
			.isEqualTo("fallback");
	}

	@Test
	void aStatedSkillsFolderBindsAndAMissingOneLeavesTheReaderOnTheClasspathDefault() {
		var source = new MapConfigurationPropertySource(Map.of("embabel-smith.skills-dir", " /tmp/skills "));
		EmbabelSmithProperties bound = new Binder(source).bind("embabel-smith", EmbabelSmithProperties.class)
			.orElseThrow(() -> new AssertionError("the record did not bind"));
		assertThat(bound.skillsDirOr()).isEqualTo("/tmp/skills");
		assertThat(new EmbabelSmithProperties(null, null, null, null, null).skillsDirOr())
			.isEqualTo("classpath:skills");
		assertThat(new EmbabelSmithProperties(null, null, null, null, "  ").skillsDirOr())
			.isEqualTo("classpath:skills");
	}

}
