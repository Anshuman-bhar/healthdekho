package com.healthdekho;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Real PostgreSQL + Flyway + Spring Security integration test against the demo fixtures.
 * Requires a DISPOSABLE empty database: set TEST_DB_URL, TEST_DB_USER, TEST_DB_PASSWORD. Skipped otherwise.
 */
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
@SpringBootTest
@AutoConfigureMockMvc
class PostgresIntegrationTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("TEST_DB_USER"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("TEST_DB_PASSWORD", ""));
        registry.add("spring.flyway.locations", () -> "classpath:db/migration,classpath:db/demo");
        registry.add("app.jwt-key", () -> "dGVzdC1vbmx5LWtleS0zMi1ieXRlcy1sb25nLXRlc3Q=");
        registry.add("healthdekho.ai.region", () -> "");
        registry.add("healthdekho.ai.model", () -> "");
    }

    static final String PASSWORD = "DemoHealth123!";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    String login(String email, String password) throws Exception {
        var body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).path("token").asText();
    }

    @Test void flywayAppliedEveryMigrationSuccessfully() {
        assertThat(db.queryForObject("select count(*) from flyway_schema_history where success", Long.class)).isGreaterThanOrEqualTo(4);
        assertThat(db.queryForObject("select count(*) from flyway_schema_history where not success", Long.class)).isZero();
    }

    @Test void invalidCredentialsAreRejectedAndProtectedRoutesNeedAToken() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"aarav.sharma@example.com\",\"password\":\"wrong-password\"}")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/policies")).andExpect(status().isUnauthorized());
    }

    @Test void seededPolicyMatchesAssessmentSampleAndIsIsolatedFromOtherCustomers() throws Exception {
        var aarav = login("aarav.sharma@example.com", PASSWORD);
        mvc.perform(get("/api/v1/policies").header("Authorization", "Bearer " + aarav))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].number").value("HDP-2026-0001"))
                .andExpect(jsonPath("$[0].maturityDate").value("2046-11-19"))
                .andExpect(jsonPath("$[0].totalBasePremium").value("300000.00"))
                .andExpect(jsonPath("$[0].principalPaid").value("1750.00"));
        mvc.perform(get("/api/v1/policies/HDP-2026-0001/installments").header("Authorization", "Bearer " + aarav))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(240));
        var rohan = login("rohan.verma@example.com", PASSWORD);
        mvc.perform(get("/api/v1/policies/HDP-2026-0001").header("Authorization", "Bearer " + rohan)).andExpect(status().isNotFound());
    }

    @Test void databaseItselfRejectsASecondActivePolicyForTheSameCustomerAndProduct() {
        assertThatThrownBy(() -> db.update("""
                insert into customer_policy(customer_id,product_id,number,code,name,type,term_months,frequency,premium,
                    sum_insured,start_date,maturity_date,coverage_status)
                select customer_id,product_id,'HDP-DUPLICATE-TEST',code,name,type,term_months,frequency,premium,
                    sum_insured,start_date,maturity_date,'ACTIVE' from customer_policy where number='HDP-2026-0001'"""))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("one_active_contract");
    }

    @Test void postedPaymentsAreImmutableInTheDatabase() {
        assertThat(db.queryForObject("select count(*) from premium_payment", Long.class)).isGreaterThan(0);
        assertThatThrownBy(() -> db.update("delete from premium_payment")).isInstanceOf(DataAccessException.class)
                .hasMessageContaining("immutable");
    }

    @Test void registrationPaymentsAndSearchBehaveAsSpecifiedAgainstPostgres() throws Exception {
        var rohan = login("rohan.verma@example.com", PASSWORD);
        var auth = "Bearer " + rohan;
        var today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
        var registration = "{\"productId\":202,\"startDate\":\"" + today + "\"}";
        var created = mvc.perform(post("/api/v1/policies").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content(registration))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.totalBasePremium").value("18000.00"))
                .andReturn().getResponse().getContentAsString();
        var number = json.readTree(created).path("number").asText();
        assertThat(number).startsWith("HDP-");
        mvc.perform(post("/api/v1/policies").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content(registration)).andExpect(status().isConflict());

        var installments = mvc.perform(get("/api/v1/policies/" + number + "/installments").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andReturn().getResponse().getContentAsString();
        long installmentId = json.readTree(installments).get(0).path("id").asLong();
        java.util.function.Function<String, String> pay = amount ->
                "{\"method\":\"UPI\",\"items\":[{\"installmentId\":" + installmentId + ",\"amount\":" + amount + "}]}";
        var key = java.util.UUID.randomUUID().toString();
        var first = mvc.perform(post("/api/v1/policies/" + number + "/payments").header("Authorization", auth)
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(pay.apply("500.00")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var retry = mvc.perform(post("/api/v1/policies/" + number + "/payments").header("Authorization", auth)
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(pay.apply("500.00")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(retry).get(0).path("reference").asText()).isEqualTo(json.readTree(first).get(0).path("reference").asText());
        mvc.perform(post("/api/v1/policies/" + number + "/payments").header("Authorization", auth)
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(pay.apply("499.00")))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/policies/" + number + "/payments").header("Authorization", auth)
                .header("Idempotency-Key", java.util.UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(pay.apply("20000.00"))).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/policies/search").param("number", number).param("dob", "2000-01-10").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].principalRemaining").value("17500.00"));
        mvc.perform(get("/api/v1/policies/search").param("name", "rohan").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/v1/policies/search").param("dob", "2000-01-10").header("Authorization", auth))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/policies/" + number + "/payments").header("Authorization", auth)
                .header("Idempotency-Key", java.util.UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(pay.apply("17500.00"))).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/policies/" + number).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalOutstanding").value("0.00"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID")).andExpect(jsonPath("$.coverageStatus").value("ACTIVE"));
    }

    @Test void recommendationWithoutProviderFailsClosedWithAnAuditRow() throws Exception {
        var rohan = login("rohan.verma@example.com", PASSWORD);
        long before = db.queryForObject("select count(*) from ai_recommendation_request where outcome='PROVIDER_FAILURE'", Long.class);
        mvc.perform(post("/api/v1/recommendations").header("Authorization", "Bearer " + rohan)
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"HEALTH\",\"preferredTermMonths\":12}"))
                .andExpect(status().isServiceUnavailable());
        assertThat(db.queryForObject("select count(*) from ai_recommendation_request where outcome='PROVIDER_FAILURE'", Long.class))
                .isEqualTo(before + 1);
    }
}
