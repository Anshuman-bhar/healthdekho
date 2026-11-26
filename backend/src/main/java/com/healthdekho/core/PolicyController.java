package com.healthdekho.core;

import static com.healthdekho.core.Contracts.*;
import java.time.LocalDate;
import java.util.List;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class PolicyController {
    private final PolicyService policies;
    private final LedgerService ledger;
    PolicyController(PolicyService policies,LedgerService ledger) { this.policies=policies; this.ledger=ledger; }
    private long owner(Jwt jwt) { return Long.parseLong(jwt.getSubject()); }

    @GetMapping("/products")
    public List<ProductView> catalog(@AuthenticationPrincipal Jwt jwt) { return policies.catalog(owner(jwt)); }
    @GetMapping("/policies")
    public List<Summary> policies(@AuthenticationPrincipal Jwt jwt) { return policies.list(owner(jwt)); }
    @GetMapping("/policies/search")
    public PageResult search(@AuthenticationPrincipal Jwt jwt,@RequestParam(required=false) String number,
            @RequestParam(required=false) String name,@RequestParam(required=false) LocalDate dob,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        return policies.search(owner(jwt),number,name,dob,page,size);
    }
    @GetMapping("/policies/{number}")
    public Summary detail(@AuthenticationPrincipal Jwt jwt,@PathVariable String number) {
        return policies.detail(owner(jwt),number);
    }
    @PostMapping("/policies/preview")
    public Preview preview(@AuthenticationPrincipal Jwt jwt,@RequestBody @Valid Registration body) {
        return policies.preview(owner(jwt),body);
    }
    @PostMapping("/policies")
    @ResponseStatus(HttpStatus.CREATED)
    public Summary create(@AuthenticationPrincipal Jwt jwt,@RequestBody @Valid Registration body) {
        return policies.register(owner(jwt),body);
    }
    @GetMapping("/policies/{number}/installments")
    public List<InstallmentView> installments(@AuthenticationPrincipal Jwt jwt,@PathVariable String number) {
        return ledger.schedule(owner(jwt),number);
    }
    @GetMapping("/policies/{number}/payments")
    public List<PaymentView> history(@AuthenticationPrincipal Jwt jwt,@PathVariable String number) {
        return ledger.history(owner(jwt),number);
    }
    @PostMapping("/policies/{number}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public List<PaymentView> pay(@AuthenticationPrincipal Jwt jwt,@PathVariable String number,
            @RequestHeader("Idempotency-Key") String key,@RequestBody @Valid PaymentBatch body) {
        return ledger.post(owner(jwt),number,key,body);
    }
}
