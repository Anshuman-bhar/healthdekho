package com.healthdekho.ai;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.healthdekho.ai.RecommendationController.Input;
import com.healthdekho.ai.RecommendationController.Item;
import com.healthdekho.ai.RecommendationController.Result;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** HTTP mapping and request validation for {@link RecommendationController}; the service is mocked. */
class RecommendationControllerTest {
    final RecommendationService service = mock(RecommendationService.class);
    final Result stored = new Result(7, "SUCCESS", Instant.parse("2026-11-20T04:00:00Z"), List.of(new Item(11, 202, "HD-HEALTH-001",
            "Family Health Cover", "HEALTH", 12, "MONTHLY", "18000.00", "500000.00", 1,
            "Family health cover suits your stated health preference.", "HIGH", false)));
    MockMvc mvc;

    @BeforeEach void signIn() {
        var jwt = Jwt.withTokenValue("t").header("alg", "HS256").subject("1001").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        mvc = MockMvcBuilders.standaloneSetup(new RecommendationController(service))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
    }

    @AfterEach void signOut() { SecurityContextHolder.clearContext(); }

    @Test void generateReturnsCreatedWithALocationForTheCallersRecommendation() throws Exception {
        when(service.generate(eq(1001L), any(Input.class))).thenReturn(stored);
        mvc.perform(post("/api/v1/recommendations").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"goals\":\"health cover\",\"preferredTermMonths\":12,\"type\":\"HEALTH\"}"))
                .andExpect(status().isCreated()).andExpect(header().string("Location", "/api/v1/recommendations/7"))
                .andExpect(jsonPath("$.outcome").value("SUCCESS")).andExpect(jsonPath("$.items[0].code").value("HD-HEALTH-001"));
        verify(service).generate(1001L, new Input(null, "health cover", 12, "HEALTH"));
    }

    @Test void allInputFieldsAreOptional() throws Exception {
        when(service.generate(eq(1001L), any(Input.class))).thenReturn(stored);
        mvc.perform(post("/api/v1/recommendations").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isCreated());
    }

    @ParameterizedTest @ValueSource(strings = {
            "{\"type\":\"OTHER\"}", "{\"type\":\"term\"}", "{\"preferredTermMonths\":0}", "{\"preferredTermMonths\":1201}"})
    void outOfRangeInputIsRejectedBeforeTheService(String body) throws Exception {
        mvc.perform(post("/api/v1/recommendations").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test void goalsLongerThanTwoHundredFortyCharactersAreRejected() throws Exception {
        mvc.perform(post("/api/v1/recommendations").contentType(MediaType.APPLICATION_JSON)
                .content("{\"goals\":\"" + "g".repeat(241) + "\"}")).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test void resultIsLookedUpForTheTokenSubject() throws Exception {
        when(service.result(1001L, 7L)).thenReturn(stored);
        mvc.perform(get("/api/v1/recommendations/7")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.items[0].selected").value(false));
        verify(service).result(1001L, 7L);
    }
}
