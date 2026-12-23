package com.agricontract.bank.infrastructure.web;

import com.agricontract.bank.application.dto.SystemLockStatus;
import com.agricontract.bank.application.usecase.GetSystemLockStatusUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** getSystemLockStatus (#912). ADMIN only: {@link AdminGatewayFilter}. */
@RestController
@RequiredArgsConstructor
public class SystemLockStatusController {

    private final GetSystemLockStatusUseCase status;

    @GetMapping("/api/v1/admin/security/locks")
    public SystemLockStatus get() {
        return status.execute();
    }
}
