/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.Payload;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// The connector-to-bot authentication contract, exercised offline: the service's OpenID
// metadata and JWKS documents stand in on an in-process server, the tokens are signed
// with a key pair this test holds, and every refusal the contract names is a reason the
// validator hands back.
class ActivityJwtValidatorTest {

	private static final String ISSUER = "https://api.botframework.com";

	private static final String AUDIENCE = "bot-app-id";

	private static final String KID = "test-key-1";

	private static final String SERVICE_URL = "https://svc.example/convo";

	private static KeyPair keyPair;

	private static KeyPair otherKeyPair;

	private static HttpServer server;

	private static ActivityJwtValidator validator;

	@BeforeAll
	static void setUp() throws Exception {
		var generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		keyPair = generator.generateKeyPair();
		otherKeyPair = generator.generateKeyPair();

		var jwks = new JWKSet(new RSAKey.Builder((RSAPublicKey) keyPair.getPublic()).keyID(KID).build()).toString();
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/.well-known/openidconfiguration", exchange -> respond(exchange, 200, """
				{"issuer":"%s","jwks_uri":"http://127.0.0.1:%d/keys"}""".formatted(ISSUER,
				server.getAddress().getPort())));
		server.createContext("/keys", exchange -> respond(exchange, 200, jwks));
		server.start();

		validator = new ActivityJwtValidator(AUDIENCE,
				"http://127.0.0.1:" + server.getAddress().getPort() + "/.well-known/openidconfiguration");
	}

	@AfterAll
	static void tearDown() {
		if (server != null) {
			server.stop(0);
		}
	}

	@Nested
	class ForATokenTheServiceSigned {

		@Test
		void acceptsItWhenEveryClaimStands() throws Exception {
			var rejection = validator.rejection(bearer(
					token(KID, ISSUER, AUDIENCE, Instant.now().plusSeconds(3600), SERVICE_URL, keyPair.getPrivate())),
					activity());

			assertThat(rejection).isEmpty();
		}

	}

	@Nested
	class ForATokenTheContractRefuses {

		@Test
		void refusesARequestWithoutAToken() {
			assertThat(validator.rejection(null, activity())).isPresent();
			assertThat(validator.rejection("Basic abc", activity())).isPresent();
		}

		@Test
		void refusesATokenIssuedForAnotherBot() throws Exception {
			var rejection = validator.rejection(bearer(token(KID, ISSUER, "other-app-id",
					Instant.now().plusSeconds(3600), SERVICE_URL, keyPair.getPrivate())), activity());

			assertThat(rejection).hasValueSatisfying(reason -> assertThat(reason).contains("App ID"));
		}

		@Test
		void refusesAnExpiredToken() throws Exception {
			var rejection = validator.rejection(bearer(
					token(KID, ISSUER, AUDIENCE, Instant.now().minusSeconds(3600), SERVICE_URL, keyPair.getPrivate())),
					activity());

			assertThat(rejection).hasValueSatisfying(reason -> assertThat(reason).contains("expired"));
		}

		@Test
		void refusesATokenThatCarriesNoExpiry() throws Exception {
			var claims = new JWTClaimsSet.Builder().issuer(ISSUER)
				.audience(AUDIENCE)
				.claim("serviceUrl", SERVICE_URL)
				.build();
			var header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KID).build();
			var jws = new JWSObject(header, new Payload(claims.toJSONObject()));
			jws.sign(new RSASSASigner(keyPair.getPrivate()));

			assertThat(validator.rejection(bearer(jws.serialize()), activity()))
				.hasValueSatisfying(reason -> assertThat(reason).contains("expiry"));
		}

		@Test
		void refusesATokenThatIsNotYetValid() throws Exception {
			var rejection = validator.rejection(bearer(token(KID, ISSUER, AUDIENCE, Instant.now().plusSeconds(3600),
					SERVICE_URL, keyPair.getPrivate(), Instant.now().plusSeconds(3600))), activity());

			assertThat(rejection).hasValueSatisfying(reason -> assertThat(reason).contains("not yet valid"));
		}

		@Test
		void refusesATokenFromAnotherIssuer() throws Exception {
			var rejection = validator.rejection(bearer(token(KID, "https://evil.example", AUDIENCE,
					Instant.now().plusSeconds(3600), SERVICE_URL, keyPair.getPrivate())), activity());

			assertThat(rejection).hasValueSatisfying(reason -> assertThat(reason).contains("issuer"));
		}

		@Test
		void refusesATokenSignedByAKeyTheServiceDoesNotList() throws Exception {
			var rejection = validator.rejection(bearer(token(KID, ISSUER, AUDIENCE, Instant.now().plusSeconds(3600),
					SERVICE_URL, otherKeyPair.getPrivate())), activity());

			assertThat(rejection).hasValueSatisfying(reason -> assertThat(reason).contains("signature"));
		}

		@Test
		void refusesATokenWhoseKidNoKeyCarries() throws Exception {
			var rejection = validator.rejection(bearer(token("unknown-key", ISSUER, AUDIENCE,
					Instant.now().plusSeconds(3600), SERVICE_URL, keyPair.getPrivate())), activity());

			assertThat(rejection).hasValueSatisfying(reason -> assertThat(reason).contains("kid"));
		}

		@Test
		void refusesATokenForAnotherConversation() throws Exception {
			var rejection = validator.rejection(bearer(token(KID, ISSUER, AUDIENCE, Instant.now().plusSeconds(3600),
					"https://svc.example/other", keyPair.getPrivate())), activity());

			assertThat(rejection).hasValueSatisfying(reason -> assertThat(reason).contains("serviceUrl"));
		}

	}

	private static String bearer(String token) {
		return "Bearer " + token;
	}

	private static TeamsActivity activity() {
		return new TeamsActivity("message", "act-1", SERVICE_URL, "msteams", null, null, null, "hi", null, null, null,
				null, null);
	}

	private static String token(String kid, String issuer, String audience, Instant expiry, String serviceUrl,
			PrivateKey signingKey) throws Exception {
		return token(kid, issuer, audience, expiry, serviceUrl, signingKey, null);
	}

	private static String token(String kid, String issuer, String audience, Instant expiry, String serviceUrl,
			PrivateKey signingKey, Instant notBefore) throws Exception {
		var claims = new JWTClaimsSet.Builder().issuer(issuer)
			.audience(audience)
			.expirationTime(Date.from(expiry))
			.notBeforeTime(Date.from(notBefore != null ? notBefore : Instant.now().minusSeconds(300)))
			.claim("serviceUrl", serviceUrl)
			.build();
		var header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).build();
		var jws = new JWSObject(header, new Payload(claims.toJSONObject()));
		JWSSigner signer = new RSASSASigner(signingKey);
		jws.sign(signer);
		return jws.serialize();
	}

	private static void respond(HttpExchange exchange, int status, String body) throws IOException {
		byte[] bytes = body.getBytes();
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream stream = exchange.getResponseBody()) {
			stream.write(bytes);
		}
	}

}
