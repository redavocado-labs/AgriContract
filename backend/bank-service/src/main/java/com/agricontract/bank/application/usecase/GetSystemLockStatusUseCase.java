package com.agricontract.bank.application.usecase;

import com.agricontract.bank.application.dto.SystemLockAction;
import com.agricontract.bank.application.dto.SystemLockStatus;
import com.agricontract.bank.application.port.SystemLockStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** Read only (bank design 3.5): ADMIN sees the lock, only the External Verifier changes it. */
@Service
@RequiredArgsConstructor
public class GetSystemLockStatusUseCase {

    private static final int MAX_HISTORY = 100;

    private final SystemLockStore locks;

    public SystemLockStatus execute() {
        // One query: the state comes from the newest change, so state and history never disagree.
        List<SystemLockAction> history = locks.history(MAX_HISTORY);
        boolean locked = !history.isEmpty() && history.get(0).action() == SystemLockAction.Type.LOCKED;
        return new SystemLockStatus(locked, locked ? history.get(0).occurredAt() : null, history);
    }
}
