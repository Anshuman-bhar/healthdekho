package com.healthdekho.ai;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/recommendations")
class RecommendationController {
    record Input(LocalDate dob, @Size(max = 240) String goals,
                 @Min(1) @Max(1200) Integer preferredTermMonths,
                 @Pattern(regexp = "TERM|HEALTH|SAVINGS") String type) {}
    record Result(long id, String outcome, Instant createdAt, List<Item> items) {}
    record Item(long id, long productId, String code, String name, String type, int termMonths,
                String frequency, String premium, String sumInsured, int rank, String rationale,
                String suitability, boolean selected) {}

    private final RecommendationService service;
    RecommendationController(RecommendationService service) { this.service = service; }

    @PostMapping
    ResponseEntity<Result> generate(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Input input) {
        var result = service.generate(Long.parseLong(jwt.getSubject()), input);
        return ResponseEntity.created(URI.create("/api/v1/recommendations/" + result.id())).body(result);
    }

    @GetMapping("/{id}")
    Result result(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return service.result(Long.parseLong(jwt.getSubject()), id);
    }
}
