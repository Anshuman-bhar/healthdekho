package com.healthdekho.identity;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class IdentityController {
    record Login(@NotBlank @Email @Size(max=254) String email, @NotBlank @Size(max=128) String password) {}
    record Token(String token) {}
    record Profile(long id, String name, String email, LocalDate dob, String phone) {}

    private final IdentityService identity;
    IdentityController(IdentityService identity) { this.identity = identity; }

    @PostMapping("/auth/login")
    ResponseEntity<Token> login(@Valid @RequestBody Login request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Token(identity.login(request)));
    }

    @GetMapping("/me")
    Profile me(@AuthenticationPrincipal Jwt jwt) {
        return identity.profile(Long.parseLong(jwt.getSubject()));
    }
}
