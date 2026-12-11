/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.util.List;
import java.util.Map;

import com.embabel.agent.core.ToolGroup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/**
 * A native build freezes {@code @ConditionalOnProperty}; these groups boot on the JVM.
 *
 * @author Ivan Rodriguez
 */
// Boot 4's @AutoConfiguration no longer exposes proxyBeanMethods to restate.
@AutoConfiguration
@EnableConfigurationProperties(CodingToolsProperties.class)
public class CodingToolsAutoConfiguration {

	private static final Logger logger = LoggerFactory.getLogger(CodingToolsAutoConfiguration.class);

	/** Registered whatever the switches say, so every run can report what it read. */
	@Bean
	public ReadPathLog codingReadPathLog() {
		return new ReadPathLog();
	}

	/** With {@code writes} off no writer is ever built for the group. */
	@Bean
	@ConditionalOnProperty(prefix = "embabel-smith.tools.file", name = "enabled", havingValue = "true",
			matchIfMissing = true)
	public CodingFileTools codingFileTools(CodingToolsProperties properties, ReadPathLog reads) {
		return CodingFileTools.at(RunRoot.of(properties.getCoding().getRoot()), properties.getCoding().isWrites(),
				reads);
	}

	@Bean
	@ConditionalOnProperty(prefix = "embabel-smith.tools.file", name = "enabled", havingValue = "true",
			matchIfMissing = true)
	public ToolGroup fileToolGroup(CodingFileTools fileTools) {
		return CodingToolGroups.fileGroup(fileTools);
	}

	/** Off until asked: {@code shell} sits in the tier vocabulary's highest band. */
	@Bean
	@ConditionalOnProperty(prefix = "embabel-smith.tools.shell", name = "enabled", havingValue = "true")
	public ToolGroup shellToolGroup(CodingToolsProperties properties) {
		CodingToolsProperties.Coding coding = properties.getCoding();
		return CodingToolGroups.shellGroup(RunRoot.of(coding.getRoot()), coding.getCommandTimeout(),
				coding.getMaxOutputChars());
	}

	/**
	 * One {@code List<ToolGroup>} bean is the channel upstream's
	 * {@code includedToolGroups} appends from.
	 */
	@Bean
	public List<ToolGroup> exposedToolGroups(CodingToolsProperties properties, ReadPathLog reads) {
		CodingToolsProperties.Coding coding = properties.getCoding();
		return ExposedToolGroups.groups(properties.getExpose(), RunRoot.of(coding.getRoot()),
				coding.getCommandTimeout(), coding.getMaxOutputChars(), reads);
	}

	/**
	 * Provider groups are read for role names only; asking an MCP-backed group for tools
	 * would handshake at start-up.
	 */
	@Bean
	public CodingToolsBootReport codingToolsBootReport(Environment environment, Map<String, ToolGroup> registered,
			Map<String, List<ToolGroup>> providerGroups) {
		CodingToolsBootReport report = CodingToolsBootReport.from(environment, registered, providerGroups);
		logger.info("[embabel-smith-tools] {}", report.describe());
		return report;
	}

}
