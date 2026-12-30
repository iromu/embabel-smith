/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import com.nimbusds.jose.JWSObject;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;

// The Bot Framework's connector-to-bot authentication, implemented as the contract
// names it: the activity's Authorization header carries a JWT signed by the Bot
// Framework service, and this verifies it against the service's own OpenID metadata —
// the static discovery document, its JWKS document, RS256, the issuer the metadata
// states, the audience the bot's Microsoft App ID, the validity period with the
// industry-standard five-minute skew, and the token's serviceUrl claim against the
// activity's own serviceUrl. A rejection is a reason string, never an exception: the
// caller turns it into the 403 the contract asks for.
class ActivityJwtValidator {

	private static final Logger log = LoggerFactory.getLogger(ActivityJwtValidator.class);

	private static final ObjectMapper MAPPER = new ObjectMapper();

	// The clock skew the connector authentication contract states for token validity.
	private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

	// The keys document is stable but may grow at any time; the contract asks every bot
	// instance to refresh its cache at least once a day.
	private static final Duration MAX_CACHE_AGE = Duration.ofHours(24);

	private final String audience;

	private final String metadataUrl;

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	private final AtomicReference<CachedKeys> cache = new AtomicReference<>();

	ActivityJwtValidator(String audience, String metadataUrl) {
		this.audience = audience;
		this.metadataUrl = metadataUrl;
	}

	// The reason this token is refused, or empty when it stands.
	Optional<String> rejection(String authorizationHeader, TeamsActivity activity) {
		if ((authorizationHeader == null) || !authorizationHeader.startsWith("Bearer ")) {
			return Optional.of("the request carries no Bearer activity token");
		}
		var token = authorizationHeader.substring("Bearer ".length()).trim();
		try {
			var jws = JWSObject.parse(token);
			var kid = jws.getHeader().getKeyID();
			var keys = keysFor(kid);
			var signingKey = (keys != null) ? keys.getKeyByKeyId(kid) : null;
			if (signingKey == null) {
				return Optional.of("no signing key in the service's JWKS document matches the token's kid");
			}
			if (!jws.verify(new RSASSAVerifier((RSAKey) signingKey))) {
				return Optional.of("the token's signature does not verify");
			}
			var claims = JWTClaimsSet.parse(jws.getPayload().toJSONObject());
			return checkClaims(claims, activity);
		}
		catch (Exception ex) {
			log.debug("an activity token could not be parsed or verified", ex);
			return Optional.of("the activity token is malformed or unreadable");
		}
	}

	private Optional<String> checkClaims(JWTClaimsSet claims, TeamsActivity activity) throws ParseException {
		var issuer = claims.getIssuer();
		if ((issuer == null) || !issuer.equals(cachedIssuer())) {
			return Optional.of("the token's issuer does not match the Bot Framework's");
		}
		List<String> audiences = claims.getAudience();
		if ((audiences == null) || !audiences.contains(this.audience)) {
			return Optional.of("the token was not issued for this bot's Microsoft App ID");
		}
		var now = Instant.now();
		var expiry = claims.getExpirationTime();
		if (expiry == null) {
			// A Bot Framework token always carries exp: one that does not is not one of
			// theirs.
			return Optional.of("the activity token carries no expiry");
		}
		if (expiry.toInstant().isBefore(now.minus(CLOCK_SKEW))) {
			return Optional.of("the activity token has expired");
		}
		var notBefore = claims.getNotBeforeTime();
		if ((notBefore != null) && notBefore.toInstant().isAfter(now.plus(CLOCK_SKEW))) {
			return Optional.of("the activity token is not yet valid");
		}
		var tokenServiceUrl = claims.getStringClaim("serviceUrl");
		if ((tokenServiceUrl != null) && (activity.serviceUrl() != null)
				&& !tokenServiceUrl.equals(activity.serviceUrl())) {
			return Optional.of("the token's serviceUrl does not match the activity's");
		}
		return Optional.empty();
	}

	private String cachedIssuer() {
		var cached = this.cache.get();
		return (cached != null) ? cached.issuer() : null;
	}

	// The keys document, fetched when the cache is absent, stale, or holds no key for
	// the token's kid — a rotated key arriving mid-flight is a refetch, not a refusal.
	private JWKSet keysFor(String kid) throws Exception {
		var cached = this.cache.get();
		if ((cached != null) && isFresh(cached) && ((kid == null) || (cached.keys().getKeyByKeyId(kid) != null))) {
			return cached.keys();
		}
		return fetchKeys();
	}

	private JWKSet fetchKeys() throws Exception {
		var metadata = MAPPER.readTree(get(this.metadataUrl));
		var issuer = metadata.path("issuer").asText(null);
		var jwksUri = metadata.path("jwks_uri").asText(null);
		if ((issuer == null) || (jwksUri == null)) {
			throw new IllegalStateException("the OpenID metadata document names no issuer or jwks_uri");
		}
		var keys = JWKSet.parse(get(jwksUri));
		this.cache.set(new CachedKeys(issuer, keys, Instant.now()));
		log.debug("refreshed the Bot Framework's signing keys from {}", jwksUri);
		return keys;
	}

	private String get(String url) throws Exception {
		var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET().build();
		var response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			throw new IllegalStateException("GET " + url + " answered " + response.statusCode());
		}
		return response.body();
	}

	private static boolean isFresh(CachedKeys cached) {
		return Duration.between(cached.fetchedAt(), Instant.now()).compareTo(MAX_CACHE_AGE) < 0;
	}

	private record CachedKeys(String issuer, JWKSet keys, Instant fetchedAt) {
	}

}
