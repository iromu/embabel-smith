/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.util.List;
import java.util.Map;

import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.spi.config.spring.ToolGroupsConfiguration;
import com.embabel.agent.spi.config.spring.ToolGroupsProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The resolver takes the first role match, so upstream's includes-built group claiming
 * {@code file} is shadowed rather than absent — which is why the report names it.
 *
 * @author Ivan Rodriguez
 */
class UpstreamIncludesCollisionIT {

	// Explicit classes: Framework 7.1 would make the detected UpstreamGroups the whole
	// context, and the report bean comes from the addon's own auto-configuration.
	@SpringBootTest(classes = { CodingToolsTestApplication.class, UpstreamGroups.class },
			properties = { "spring.main.web-application-type=none",
					"embabel.agent.platform.tools.includes.file.tools=anything" })
	@org.junit.jupiter.api.Nested
	@DisplayName("with upstream's configuration present")
	class WithUpstreamConfiguration {

		@Autowired
		private ApplicationContext context;

		@Autowired
		private CodingToolsBootReport report;

		@Test
		@DisplayName("the property registers a second group claiming role file")
		void secondClaimantAppears() {
			assertThat(this.context.getBeanNamesForType(ToolGroup.class)).as("our own group").contains("fileToolGroup");
			List<?> included = this.context.getBean("includedToolGroups", List.class);
			assertThat(included).as("upstream built one group from the includes map").hasSize(1);
			List<String> upstreamRoles = included.stream().map(UpstreamIncludesCollisionIT::roleOf).toList();
			assertThat(upstreamRoles).containsExactly(CodingToolGroups.FILE_ROLE);
			Map<String, ToolGroup> ours = this.context.getBeansOfType(ToolGroup.class);
			assertThat(ours.values().stream().map(UpstreamIncludesCollisionIT::roleOf))
				.as("both claimants answer the same role")
				.contains(CodingToolGroups.FILE_ROLE);
		}

		@Test
		@DisplayName("the report names the claimant our group shadows, and what it is backed by")
		void reportNamesTheShadowedSource() {
			assertThat(this.report.shadowedByUs()).as("our group answers 'file', and so does upstream's")
				.containsKey(CodingToolGroups.FILE_ROLE);
			assertThat(this.report.shadowedByUs().get(CodingToolGroups.FILE_ROLE))
				.startsWith("embabel.agent.platform.tools.includes.file")
				.contains("MCP-backed");
			// Named in the shadowing clause specifically: the line carries the role in
			// other clauses too, so a bare "file=" would be satisfied by the report
			// saying anything at all about the group.
			assertThat(this.report.describe()).contains("ours shadowing {file=");
		}

	}

	// Explicit classes: without them the boot would detect UpstreamGroups from the
	// enclosing class and load the very configuration this case says is absent.
	@SpringBootTest(classes = CodingToolsTestApplication.class,
			properties = { "spring.main.web-application-type=none",
					"embabel.agent.platform.tools.includes.file.tools=anything" })
	@org.junit.jupiter.api.Nested
	@DisplayName("without it")
	class WithoutUpstreamConfiguration {

		@Autowired
		private ApplicationContext context;

		@Autowired
		private CodingToolsBootReport report;

		@Test
		@DisplayName("the same property registers nothing, so the collision is upstream's configuration")
		void propertyAloneRegistersNoGroup() {
			assertThat(this.context.getBeanNamesForType(ToolGroup.class)).containsExactly("fileToolGroup");
			assertThat(this.context.containsBean("includedToolGroups")).isFalse();
		}

		@Test
		@DisplayName("and nothing is shadowed here, which is what makes the other case's claim a claim")
		void nothingIsShadowed() {
			// The property is present in this boot too — that is what the pair is for: a
			// report that read upstream's includes map and stopped there would call this
			// a shadow, and no run can observe one.
			assertThat(
					this.context.getEnvironment().containsProperty("embabel.agent.platform.tools.includes.file.tools"))
				.as("nothing built a group from it, which is not the same as the property being missing")
				.isTrue();
			assertThat(this.report.shadowedByUs()).isEmpty();
			// The shadowing clause specifically, for the same reason the positive case
			// names it: a bare "file=" would pass on a report silent about collisions.
			assertThat(this.report.describe()).doesNotContain("ours shadowing {file");
		}

	}

	/**
	 * Upstream's own group-authoring configuration, with its properties bound — the
	 * configuration a boot that pulls the Embabel starter already has.
	 */
	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(ToolGroupsProperties.class)
	@Import(ToolGroupsConfiguration.class)
	static class UpstreamGroups {

	}

	private static String roleOf(Object group) {
		return ((ToolGroup) group).getMetadata().getRole();
	}

}
