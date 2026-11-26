package com.healthdekho.identity;

import java.time.Instant;
import java.time.Duration;
import com.healthdekho.core.Customer;
import com.healthdekho.core.CustomerRepository;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class IdentityService {
    private final CustomerRepository customers;
    private final PasswordEncoder passwords;
    private final JwtEncoder tokens;
    private final String dummyHash;

    IdentityService(CustomerRepository customers, PasswordEncoder passwords, JwtEncoder tokens) {
        this.customers = customers;
        this.passwords = passwords;
        this.tokens = tokens;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    String login(IdentityController.Login login) {
        var account = customers.findByEmail(login.email().strip().toLowerCase(Locale.ROOT));
        var valid = passwords.matches(login.password(), account.map(Customer::getPasswordHash).orElse(dummyHash));
        var active = account.filter(c -> valid && c.isActive()).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password."));
        var now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(SecurityConfiguration.ISSUER)
                .audience(List.of(SecurityConfiguration.AUDIENCE)).subject(active.getId().toString())
                .issuedAt(now).expiresAt(now.plus(Duration.ofMinutes(30))).build();
        return tokens.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    IdentityController.Profile profile(long id) {
        return customers.findById(id).filter(Customer::isActive)
                .map(c -> new IdentityController.Profile(c.getId(), c.getName(), c.getEmail(), c.getDob(), c.getContact()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account unavailable."));
    }
}
