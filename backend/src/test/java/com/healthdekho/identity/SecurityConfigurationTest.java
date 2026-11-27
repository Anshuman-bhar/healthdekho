package com.healthdekho.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

/** Key length, token validation (issuer, audience, expiry, signature), password hashing and CORS policy. */
class SecurityConfigurationTest {
    static final String KEY = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    final SecurityConfiguration config = new SecurityConfiguration();
    final SecretKey key = config.signingKey(KEY);
    final JwtEncoder encoder = config.encoder(key);
    final JwtDecoder decoder = config.decoder(key);

    private String token(JwtEncoder with, String issuer, List<String> audience, Instant expires) {
        var claims = JwtClaimsSet.builder().issuer(issuer).subject("1001").issuedAt(expires.minusSeconds(600)).expiresAt(expires);
        if (audience != null) claims.audience(audience);
        return with.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
    }

    @Test void signingKeyMustDecodeToAtLeastThirtyTwoBytes() {
        assertThatThrownBy(() -> config.signingKey(Base64.getEncoder().encodeToString(new byte[31])))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("32");
        assertThatThrownBy(() -> config.signingKey("not base64!")).isInstanceOf(IllegalArgumentException.class);
        assertThat(config.signingKey(Base64.getEncoder().encodeToString(new byte[32])).getAlgorithm()).isEqualTo("HmacSHA256");
    }

    @Test void decoderAcceptsOnlyTokensFromThisIssuerAudienceKeyAndTimeWindow() {
        var future = Instant.now().plusSeconds(600);
        assertThat(decoder.decode(token(encoder, "healthdekho", List.of("healthdekho-customer"), future)).getSubject()).isEqualTo("1001");
        var other = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec("ffffffffffffffffffffffffffffffff".getBytes(), "HmacSHA256")));
        assertThatThrownBy(() -> decoder.decode(token(encoder, "someone-else", List.of("healthdekho-customer"), future)))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(token(encoder, "healthdekho", List.of("another-app"), future)))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(token(encoder, "healthdekho", null, future))).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(token(encoder, "healthdekho", List.of("healthdekho-customer"), Instant.now().minusSeconds(120))))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(token(other, "healthdekho", List.of("healthdekho-customer"), future)))
                .isInstanceOf(JwtException.class);
    }

    @Test void passwordsAreHashedWithSaltedBcrypt() {
        var passwords = config.passwords();
        var hash = passwords.encode("DemoHealth123!");
        assertThat(hash).startsWith("$2").isNotEqualTo(passwords.encode("DemoHealth123!"));
        assertThat(passwords.matches("DemoHealth123!", hash)).isTrue();
        assertThat(passwords.matches("other", hash)).isFalse();
    }

    @ParameterizedTest @ValueSource(strings = {"/api/v1/policies", "/api/v1/auth/login"})
    void corsAllowsOnlyTheConfiguredFrontendOriginOnApiPaths(String path) {
        var source = config.corsConfigurationSource("http://localhost:5173");
        var cors = source.getCorsConfiguration(new MockHttpServletRequest("GET", path));
        assertThat(cors).isNotNull();
        assertThat(cors.getAllowedOrigins()).containsExactly("http://localhost:5173");
        assertThat(cors.getAllowedMethods()).containsExactly("GET", "POST", "OPTIONS");
        assertThat(cors.getAllowedHeaders()).containsExactly("Authorization", "Content-Type", "Idempotency-Key");
        assertThat(source.getCorsConfiguration(new MockHttpServletRequest("GET", "/other"))).isNull();
    }
}
