package com.healthdekho.identity;

import static com.healthdekho.core.Fixtures.assertStatus;
import static com.healthdekho.core.Fixtures.customer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.healthdekho.core.CustomerRepository;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Login and profile rules with real BCrypt and real JWT signing, but no database. */
class IdentityServiceTest {
    static final String KEY = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    final SecurityConfiguration config = new SecurityConfiguration();
    final CustomerRepository customers = mock(CustomerRepository.class);
    final PasswordEncoder passwords = new BCryptPasswordEncoder(4);
    final IdentityService identity = new IdentityService(customers, passwords, config.encoder(config.signingKey(KEY)));

    private void account(boolean active) {
        var c = customer(1001, "aarav.sharma@example.com", passwords.encode("DemoHealth123!"), "Aarav Sharma",
                LocalDate.parse("1990-04-15"), active);
        when(customers.findByEmail("aarav.sharma@example.com")).thenReturn(Optional.of(c));
        when(customers.findById(1001L)).thenReturn(Optional.of(c));
    }

    private IdentityController.Login login(String email, String password) { return new IdentityController.Login(email, password); }

    @Test void loginIssuesAShortLivedTokenForTheCustomerWithTheExpectedIssuerAndAudience() {
        account(true);
        var token = identity.login(login("  Aarav.Sharma@Example.com ", "DemoHealth123!"));
        var jwt = config.decoder(config.signingKey(KEY)).decode(token);
        assertThat(jwt.getSubject()).isEqualTo("1001");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("healthdekho");
        assertThat(jwt.getAudience()).containsExactly("healthdekho-customer");
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(30));
    }

    @Test void wrongPasswordUnknownEmailAndInactiveAccountsAreIndistinguishable() {
        account(true);
        assertStatus(() -> identity.login(login("aarav.sharma@example.com", "wrong")), HttpStatus.UNAUTHORIZED);
        assertStatus(() -> identity.login(login("nobody@example.com", "DemoHealth123!")), HttpStatus.UNAUTHORIZED);
        account(false);
        assertStatus(() -> identity.login(login("aarav.sharma@example.com", "DemoHealth123!")), HttpStatus.UNAUTHORIZED);
    }

    @Test void profileReturnsTheActiveCustomerOnly() {
        account(true);
        var profile = identity.profile(1001);
        assertThat(profile.id()).isEqualTo(1001);
        assertThat(profile.name()).isEqualTo("Aarav Sharma");
        assertThat(profile.email()).isEqualTo("aarav.sharma@example.com");
        assertThat(profile.dob()).isEqualTo("1990-04-15");
        assertThat(profile.phone()).isEqualTo("+91-90000-00000");
        assertStatus(() -> identity.profile(404), HttpStatus.UNAUTHORIZED);
        account(false);
        assertStatus(() -> identity.profile(1001), HttpStatus.UNAUTHORIZED);
    }
}
