/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The served frontend replaces itself when a new build lands: the entry document
 * revalidates on every load, the fingerprinted assets behind it cache for a year, and
 * every asset reference in the document carries the build stamp, so even a document
 * cached by an intermediary still names the fresh bundle.
 */
// The SERVLET type is stated because a dependency jar's application.yml carries
// web-application-type=none, and the main app's rebind lives in main(), which a test
// never runs.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
				"OPENAI_CUSTOM_API_KEY=sk-studio-test", "OPENAI_CUSTOM_MODELS=studio-test-model",
				"embabel.models.default-llm=studio-test-model", })
class StaticCacheHeadersIT {

	@LocalServerPort
	int port;

	private final HttpClient client = HttpClient.newHttpClient();

	private HttpResponse<String> get(String path) throws Exception {
		return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + this.port + path)).GET().build(),
				HttpResponse.BodyHandlers.ofString());
	}

	@Nested
	class TheEntryDocument {

		@Test
		void theIndexRevalidatesOnEveryLoad() throws Exception {
			HttpResponse<String> response = get("/");
			assertThat(response.statusCode()).isEqualTo(200);
			assertThat(response.headers().firstValue("Cache-Control")).hasValue("no-cache");
		}

		@Test
		void anSpaRouteServesTheIndexWithTheSamePolicy() throws Exception {
			HttpResponse<String> response = get("/author");
			assertThat(response.statusCode()).isEqualTo(200);
			assertThat(response.headers().firstValue("Cache-Control")).hasValue("no-cache");
		}

		@Test
		void everyAssetReferenceCarriesTheBuildStamp() throws Exception {
			assertThat(get("/").body()).containsPattern("/assets/[^\"]+\\?t=\\d+");
		}

	}

	@Nested
	class TheFingerprintedAssets {

		@Test
		void anAssetIsCacheableForAYear() throws Exception {
			Matcher matcher = Pattern.compile("src=\"(/assets/[^\"]+)\"").matcher(get("/").body());
			assertThat(matcher.find()).isTrue();

			HttpResponse<String> response = get(matcher.group(1));
			assertThat(response.statusCode()).isEqualTo(200);
			String cacheControl = response.headers().firstValue("Cache-Control").orElse("");
			assertThat(cacheControl).contains("max-age=31536000").contains("immutable");
		}

	}

}
