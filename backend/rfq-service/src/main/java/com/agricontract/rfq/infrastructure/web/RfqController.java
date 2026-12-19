package com.agricontract.rfq.infrastructure.web;

import com.agricontract.rfq.application.dto.Actor;
import com.agricontract.rfq.application.dto.MatchView;
import com.agricontract.rfq.application.dto.PageView;
import com.agricontract.rfq.application.dto.RfqInput;
import com.agricontract.rfq.application.dto.RfqView;
import com.agricontract.rfq.application.usecase.ListRfqMatches;
import com.agricontract.rfq.application.usecase.ManageRfqs;
import com.agricontract.rfq.application.usecase.ReadRfqs;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** /api/v1/rfqs/** (supplementary-services-api.yaml, x-owner rfq-service, x-auth BUYER). */
@Validated
@RestController
@RequestMapping("/api/v1/rfqs")
public class RfqController {

    private final ManageRfqs manage;
    private final ReadRfqs reads;
    private final ListRfqMatches matches;

    public RfqController(ManageRfqs manage, ReadRfqs reads, ListRfqMatches matches) {
        this.manage = manage;
        this.reads = reads;
        this.matches = matches;
    }

    @GetMapping
    public PageView<RfqView> listMyRfqs(Authentication auth,
                                        @RequestHeader(value = "X-Correlation-Id", required = false) String correlation,
                                        @RequestParam(required = false) RfqStatusParam status,
                                        @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
                                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return reads.list(actor(auth, correlation), status == null ? null : status.name(), page, size);
    }

    @PostMapping
    public ResponseEntity<RfqView> createRfq(Authentication auth,
                                             @RequestHeader(value = "X-Correlation-Id", required = false) String correlation,
                                             @RequestHeader("Idempotency-Key") UUID key,
                                             @RequestBody RfqInputRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(manage.create(actor(auth, correlation), key, input(body)));
    }

    @GetMapping("/{rfqId}")
    public RfqView getRfq(Authentication auth,
                          @RequestHeader(value = "X-Correlation-Id", required = false) String correlation,
                          @PathVariable UUID rfqId) {
        return reads.get(actor(auth, correlation), rfqId);
    }

    @PutMapping("/{rfqId}")
    public RfqView updateRfq(Authentication auth,
                             @RequestHeader(value = "X-Correlation-Id", required = false) String correlation,
                             @RequestHeader("Idempotency-Key") UUID key, @PathVariable UUID rfqId,
                             @RequestBody RfqInputRequest body) {
        return manage.update(actor(auth, correlation), rfqId, key, input(body));
    }

    @DeleteMapping("/{rfqId}")
    public ResponseEntity<Void> deleteRfqDraft(Authentication auth,
                                               @RequestHeader(value = "X-Correlation-Id", required = false) String correlation,
                                               @PathVariable UUID rfqId) {
        manage.deleteDraft(actor(auth, correlation), rfqId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{rfqId}/publish")
    public RfqView publishRfq(Authentication auth,
                              @RequestHeader(value = "X-Correlation-Id", required = false) String correlation,
                              @RequestHeader("Idempotency-Key") UUID key, @PathVariable UUID rfqId) {
        return manage.publish(actor(auth, correlation), rfqId, key);
    }

    @PostMapping("/{rfqId}/close")
    public ResponseEntity<Void> closeRfq(Authentication auth,
                                         @RequestHeader(value = "X-Correlation-Id", required = false) String correlation,
                                         @RequestHeader("Idempotency-Key") UUID key, @PathVariable UUID rfqId) {
        manage.close(actor(auth, correlation), rfqId, key);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{rfqId}/copy")
    public ResponseEntity<RfqView> copyRfq(Authentication auth,
                                           @RequestHeader(value = "X-Correlation-Id", required = false) String correlation,
                                           @RequestHeader("Idempotency-Key") UUID key, @PathVariable UUID rfqId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(manage.copy(actor(auth, correlation), rfqId, key));
    }

    @GetMapping("/{rfqId}/matches")
    public PageView<MatchView> listRfqMatches(Authentication auth,
                                              @RequestHeader(value = "X-Correlation-Id", required = false) String correlation,
                                              @PathVariable UUID rfqId,
                                              @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
                                              @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return matches.list(actor(auth, correlation), rfqId, page, size);
    }

    public enum RfqStatusParam { DRAFT, OPEN, CLOSED }

    private static Actor actor(Authentication auth, String correlation) {
        Set<String> roles = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_")).map(a -> a.substring(5)).collect(Collectors.toSet());
        return new Actor((UUID) auth.getPrincipal(), roles,
                correlation == null || correlation.isBlank() || correlation.length() > 128 ? null : correlation);
    }

    private static RfqInput input(RfqInputRequest b) {
        return new RfqInput(b.coffeeType(), b.maxMoisturePercent(), b.maxForeignMatterPercent(),
                b.maxBlackBrokenBeansPercent(), b.quantityKg(), b.priceCeiling(), b.sourceProvinceCodes(),
                b.needByDate(), b.requireEudrPass(), b.expiresAt(), b.note());
    }
}
