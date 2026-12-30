/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.core.ToolGroupDescription;
import com.embabel.agent.core.ToolGroupPermission;
import com.embabel.agent.tools.mcp.McpToolGroup;
import com.embabel.agent.tools.mcp.ToolCallContextMcpMetaConverter;
import io.modelcontextprotocol.client.McpSyncClient;
import org.iromu.embabel.smith.specformat.io.Yaml;
import org.iromu.embabel.smith.specformat.model.AgentSpecToolGroups;
import org.iromu.embabel.smith.specformat.model.ToolGroupDeclaration;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Registers the tool groups the configured spec sources declare. The resolver is built
 * from Spring beans at boot and never changes after, so a declaration can only join
 * through the {@code List<ToolGroup>} provider channel. Where a role is already claimed,
 * the platform's first match keeps answering it — the declaration adds, it does not
 * displace.
 *
 * @author Ivan Rodriguez
 */
@AutoConfiguration
@ConditionalOnClass(McpSyncClient.class)
@EnableConfigurationProperties(EmbabelSmithProperties.class)
public class AgentSpecToolGroupsAutoConfiguration {

	private static final Logger log = LoggerFactory.getLogger(AgentSpecToolGroupsAutoConfiguration.class);

	/** Upstream's own default provider ({@code Constants.EMBABEL_PROVIDER}). */
	private static final String DEFAULT_PROVIDER = "embabel";

	/**
	 * The tool groups the configured sources declare, in declaration order.
	 * @param properties the boot's spec sources
	 * @param clients the boot's MCP clients, empty when none is configured
	 * @return the declared groups, for the platform's resolver to compose with its own
	 */
	@Bean
	List<ToolGroup> specDeclaredToolGroups(EmbabelSmithProperties properties, List<McpSyncClient> clients) {
		List<ToolGroup> groups = new ArrayList<>();
		for (String uri : properties.sources()) {
			scan(uri, clients, groups);
		}
		return List.copyOf(groups);
	}

	// A source that cannot be resolved at boot is a warning, not a failed boot: the
	// groups it would have declared are absent, and every other group answers as before.
	private void scan(String uri, List<McpSyncClient> clients, List<ToolGroup> into) {
		ResolvedSpecSource source;
		try {
			source = SpecSource.parse(uri).resolve();
		}
		catch (RuntimeException ex) {
			log.warn("Spec source '{}' could not be scanned for tool groups: {}", uri, ex.getMessage());
			return;
		}
		for (ResolvedSpec spec : source.specs()) {
			declared(spec, clients).forEach(into::add);
		}
	}

	static List<ToolGroup> declared(ResolvedSpec spec, List<McpSyncClient> clients) {
		Path file = spec.root().resolve(AgentSpecToolGroups.FILE);
		if (!Files.isRegularFile(file)) {
			return List.of();
		}
		AgentSpecToolGroups declaration;
		try {
			declaration = Yaml.mapper().readValue(Files.readString(file), AgentSpecToolGroups.class);
		}
		catch (IOException | RuntimeException ex) {
			log.warn("Spec '{}' declares {} which could not be read: {}", spec.name(), AgentSpecToolGroups.FILE,
					ex.getMessage());
			return List.of();
		}
		List<ToolGroup> groups = new ArrayList<>();
		declaration.includes()
			.forEach((role, declared) -> groups.add(toToolGroup(spec.name(), role, declared, declaration, clients)));
		return groups;
	}

	private static ToolGroup toToolGroup(String specName, String role, ToolGroupDeclaration declared,
			AgentSpecToolGroups declaration, List<McpSyncClient> clients) {
		String description = notBlank(declared.description()) ? declared.description() : role;
		String provider = notBlank(declared.provider()) ? declared.provider() : DEFAULT_PROVIDER;
		List<String> tools = declared.tools();
		List<String> excludes = declaration.excludes();
		log.info("Exposing tool group {} declared by spec '{}'", role, specName);
		return new McpToolGroup(ToolGroupDescription.create(description, role), provider, role,
				Set.of(ToolGroupPermission.INTERNET_ACCESS), clients, (ToolCallback callback) -> {
					String name = callback.getToolDefinition().name();
					return tools.stream().anyMatch(name::endsWith) && excludes.stream().noneMatch(name::endsWith);
				}, ToolCallContextMcpMetaConverter.passThrough());
	}

	private static boolean notBlank(String value) {
		return (value != null) && !value.isBlank();
	}

}
