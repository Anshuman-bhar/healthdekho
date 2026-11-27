package com.healthdekho.core;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.healthdekho.core.Contracts.*;
import java.time.LocalDate;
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

/** HTTP mapping, validation and caller identity for {@link PolicyController}; services are mocked. */
class PolicyControllerTest {
    final PolicyService policies = mock(PolicyService.class);
    final LedgerService ledger = mock(LedgerService.class);
    MockMvc mvc;

    @BeforeEach void signIn() {
        var jwt = Jwt.withTokenValue("t").header("alg", "HS256").subject("1001").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        mvc = MockMvcBuilders.standaloneSetup(new PolicyController(policies, ledger))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver()).build();
    }

    @AfterEach void signOut() { SecurityContextHolder.clearContext(); }

    private Summary summary() {
        return new Summary("HDP-2026-0001", "Aarav Sharma", LocalDate.parse("1990-04-15"), 202, "HD-HEALTH-001", "Family Health Cover",
                "HEALTH", 12, "MONTHLY", "1500.00", "500000.00", LocalDate.parse("2026-11-20"), LocalDate.parse("2027-11-19"),
                "ACTIVE", "PENDING", "18000.00", "0.00", "18000.00", "0.00", "18000.00");
    }

    @Test void readEndpointsUseTheSubjectOfTheTokenAsTheOwner() throws Exception {
        when(policies.catalog(1001L)).thenReturn(List.of(new ProductView(202, "HD-HEALTH-001", "Family Health Cover", "HEALTH", 12,
                "MONTHLY", "1500.00", "500000.00")));
        when(policies.list(1001L)).thenReturn(List.of(summary()));
        when(policies.detail(1001L, "HDP-2026-0001")).thenReturn(summary());
        when(ledger.schedule(1001L, "HDP-2026-0001")).thenReturn(List.of());
        when(ledger.history(1001L, "HDP-2026-0001")).thenReturn(List.of());

        mvc.perform(get("/api/v1/products")).andExpect(status().isOk()).andExpect(jsonPath("$[0].code").value("HD-HEALTH-001"));
        mvc.perform(get("/api/v1/policies")).andExpect(status().isOk()).andExpect(jsonPath("$[0].number").value("HDP-2026-0001"));
        mvc.perform(get("/api/v1/policies/HDP-2026-0001")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOutstanding").value("18000.00"));
        mvc.perform(get("/api/v1/policies/HDP-2026-0001/installments")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/policies/HDP-2026-0001/payments")).andExpect(status().isOk());
        verify(ledger).schedule(1001L, "HDP-2026-0001");
        verify(ledger).history(1001L, "HDP-2026-0001");
    }

    @Test void searchDefaultsToFirstPageOfTwentyAndPassesCriteriaThrough() throws Exception {
        when(policies.search(eq(1001L), any(), any(), any(), anyInt(), anyInt())).thenReturn(new PageResult(List.of(), 0, 20, 0, 0));
        mvc.perform(get("/api/v1/policies/search").param("name", "rohan")).andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(20));
        verify(policies).search(1001L, null, "rohan", null, 0, 20);
        mvc.perform(get("/api/v1/policies/search").param("number", "HDP-1").param("dob", "2000-01-10")
                .param("page", "2").param("size", "5")).andExpect(status().isOk());
        verify(policies).search(1001L, "HDP-1", null, LocalDate.parse("2000-01-10"), 2, 5);
    }

    @Test void previewReturnsOkAndCreateReturnsCreated() throws Exception {
        var body = "{\"productId\":202,\"startDate\":\"2026-11-20\",\"recommendationItemId\":9}";
        when(policies.preview(eq(1001L), any())).thenReturn(new Preview(LocalDate.parse("2026-11-20"), LocalDate.parse("2027-11-19"), 12, "18000.00"));
        when(policies.register(eq(1001L), any())).thenReturn(summary());
        mvc.perform(post("/api/v1/policies/preview").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.installmentCount").value(12));
        mvc.perform(post("/api/v1/policies").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.number").value("HDP-2026-0001"));
        verify(policies).register(1001L, new Registration(202L, LocalDate.parse("2026-11-20"), 9L));
    }

    @ParameterizedTest @ValueSource(strings = {
            "{\"startDate\":\"2026-11-20\"}",
            "{\"productId\":202}",
            "{\"productId\":0,\"startDate\":\"2026-11-20\"}",
            "{\"productId\":202,\"startDate\":\"2026-11-20\",\"recommendationItemId\":-1}"})
    void invalidRegistrationsNeverReachTheService(String body) throws Exception {
        mvc.perform(post("/api/v1/policies").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(policies);
    }

    @Test void paymentRequiresAnIdempotencyKeyAndPostsTheBatchWithIt() throws Exception {
        var body = "{\"method\":\"UPI\",\"items\":[{\"installmentId\":1,\"amount\":500.00}]}";
        when(ledger.post(eq(1001L), eq("HDP-1"), eq("key-1"), any())).thenReturn(List.of());
        mvc.perform(post("/api/v1/policies/HDP-1/payments").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/policies/HDP-1/payments").header("Idempotency-Key", "key-1")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        verify(ledger, times(1)).post(eq(1001L), eq("HDP-1"), eq("key-1"), any());
    }

    @ParameterizedTest @ValueSource(strings = {
            "{\"method\":\"UPI\",\"items\":[]}",
            "{\"items\":[{\"installmentId\":1,\"amount\":5.00}]}",
            "{\"method\":\"UPI\",\"items\":[{\"installmentId\":1,\"amount\":0.00}]}",
            "{\"method\":\"UPI\",\"items\":[{\"installmentId\":1,\"amount\":5.001}]}",
            "{\"method\":\"UPI\",\"items\":[{\"installmentId\":0,\"amount\":5.00}]}",
            "{\"method\":\"BITCOIN\",\"items\":[{\"installmentId\":1,\"amount\":5.00}]}"})
    void invalidPaymentBatchesNeverReachTheLedger(String body) throws Exception {
        mvc.perform(post("/api/v1/policies/HDP-1/payments").header("Idempotency-Key", "key-1")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(ledger);
    }
}
