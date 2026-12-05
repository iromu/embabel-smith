/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2a;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.embabel.smith.runtime.SmithRuntimeApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One artifact, started twice, each instance describing the source its own environment
 * named. This is the container scenario of requirement "Configuration is environmental
 * and never baked" made checkable on a JVM: two contexts from this one classpath, both up
 * at the same time, neither rebuilt or reconfigured after the other started. The image
 * half of the same claim is {@code docker/smoke.sh}, which is the only place the native
 * build's own decisions can be seen.
 *
 * <p>
 * <b>Why the source arrives as a command-line property.</b> {@code application.yml} gives
 * {@code smith.a2a.source} the value {@code ${SMITH_AGENT_SOURCE:}}, so the key has to be
 * set above the config file for the instance to see it — which is also why the launcher
 * and the container set it through the environment rather than through a file.
 *
 * <p>
 * <b>Why the two source folders outlive the reads.</b> Nothing copies them into the
 * context: a deployed scope lists its steps from the folder on every request, so a source
 * deleted before the second card is read would describe the first instance for the wrong
 * reason.
 *
 * @author Ivan Rodriguez
 */
class A2aOneClasspathTwoSourcesTest {

	@Test
	void eachInstanceAdvertisesTheGoalsItsOwnSourceExports(@TempDir Path tmp) {
		var explainSource = A2aTestPacks.library(tmp.resolve("explain-source"), A2aTestPacks.EXPLAIN);
		var extractSource = A2aTestPacks.library(tmp.resolve("extract-source"), A2aTestPacks.EXTRACT);

		var explain = serving(explainSource, tmp);
		var extract = serving(extractSource, tmp);
		try {
			assertThat(skills(explain)).as("the card of the instance given the explain pack")
				.containsExactly("explainDone");
			assertThat(skills(extract)).as("the card of the instance given the extract pack")
				.containsExactly("briefDone");
			assertThat(skills(explain)).as("not one card read twice").isNotEqualTo(skills(extract));
		}
		finally {
			explain.close();
			extract.close();
		}
	}

	private static ConfigurableApplicationContext serving(Path source, Path traceDir) {
		return new SpringApplicationBuilder(SmithRuntimeApplication.class).web(WebApplicationType.SERVLET)
			.run("--spring.main.web-application-type=SERVLET", "--server.port=0", "--smith.a2a.enabled=true",
					"--smith.a2a.trust-tier=STANDARD", "--smith.a2a.trace-dir=" + traceDir,
					"--smith.a2a.source=folder:" + source, "--OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
					"--OPENAI_CUSTOM_API_KEY=sk-a2a-test", "--OPENAI_CUSTOM_MODELS=a2a-test-model",
					"--embabel.models.default-llm=a2a-test-model");
	}

	private static List<String> skills(ConfigurableApplicationContext context) {
		var port = ((WebServerApplicationContext) context).getWebServer().getPort();
		var response = new A2aClient(port).get("/" + A2aConfiguration.ENDPOINT_PATH + "/.well-known/agent.json");
		assertThat(response.statusCode()).as("card request against port %d", port).isEqualTo(200);

		var names = new ArrayList<String>();
		A2aClient.json(response.body()).path("skills").forEach((skill) -> names.add(skill.path("name").asText()));
		return names;
	}

}
