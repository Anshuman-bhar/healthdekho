package com.healthdekho.identity;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The real security filter chain in front of {@link IdentityController}: public routes, bearer tokens and CORS. */
@WebMvcTest(IdentityController.class)
@Import(SecurityConfiguration.class)
@TestPropertySource(properties = {
        "app.jwt-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.frontend-origin=http://localhost:5173"})
class SecurityFilterChainTest {
    @Autowired MockMvc mvc;
    @Autowired JwtEncoder encoder;
    @MockitoBean IdentityService identity;

    private String bearer(String issuer, List<String> audience, Instant expires) {
        var claims = JwtClaimsSet.builder().issuer(issuer).subject("1001").issuedAt(expires.minusSeconds(600)).expiresAt(expires);
        if (audience != null) claims.audience(audience);
        return "Bearer " + encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
    }

    private String valid() { return bearer("healthdekho", List.of("healthdekho-customer"), Instant.now().plusSeconds(600)); }

    @Test void loginIsPublicAndNeverCached() throws Exception {
        when(identity.login(any())).thenReturn("signed.jwt.value");
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"aarav.sharma@example.com\",\"password\":\"DemoHealth123!\"}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.token").value("signed.jwt.value"));
    }

    @Test void invalidLoginPayloadsAreRejectedBeforeTheService() throws Exception {
        for (var body : List.of("{\"email\":\"not-an-email\",\"password\":\"x\"}", "{\"email\":\"a@b.co\",\"password\":\"\"}", "{}")) {
            mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(identity);
    }

    @Test void protectedRoutesNeedAValidTokenFromThisIssuerAndAudience() throws Exception {
        when(identity.profile(1001L)).thenReturn(new IdentityController.Profile(1001, "Aarav Sharma", "aarav.sharma@example.com",
                LocalDate.parse("1990-04-15"), "+91-90000-00000"));
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer garbage")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").header("Authorization", bearer("other", List.of("healthdekho-customer"), Instant.now().plusSeconds(600))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").header("Authorization", bearer("healthdekho", List.of("elsewhere"), Instant.now().plusSeconds(600))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").header("Authorization", bearer("healthdekho", List.of("healthdekho-customer"), Instant.now().minusSeconds(300))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").header("Authorization", valid()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Aarav Sharma")).andExpect(jsonPath("$.phone").value("+91-90000-00000"));
    }

    @Test void healthProbeIsPublicButOtherRoutesAreNot() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isNotFound());
        mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/login")).andExpect(status().isUnauthorized());
    }

    @Test void preflightIsAnsweredOnlyForTheConfiguredFrontendOrigin() throws Exception {
        mvc.perform(options("/api/v1/me").header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET").header("Access-Control-Request-Headers", "Authorization"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        mvc.perform(options("/api/v1/me").header("Origin", "http://evil.example")
                .header("Access-Control-Request-Method", "GET")).andExpect(status().isForbidden());
    }
}
