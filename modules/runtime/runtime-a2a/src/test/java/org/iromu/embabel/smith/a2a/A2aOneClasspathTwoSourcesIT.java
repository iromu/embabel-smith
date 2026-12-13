/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

class A2aOneClasspathTwoSourcesIT {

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
		return new SpringApplicationBuilder(EmbabelSmithA2aApplication.class).web(WebApplicationType.SERVLET)
			.run("--spring.main.web-application-type=SERVLET", "--server.port=0", "--embabel-smith.a2a.enabled=true",
					"--embabel-smith.a2a.trust-tier=STANDARD", "--embabel-smith.a2a.trace-dir=" + traceDir,
					"--embabel-smith.a2a.source=folder:" + source, "--OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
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
