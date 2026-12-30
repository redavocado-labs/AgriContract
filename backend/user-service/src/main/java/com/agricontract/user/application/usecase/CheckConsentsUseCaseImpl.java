package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.ConsentCheckQuery;
import com.agricontract.user.application.dto.ConsentStateResponse;
import com.agricontract.user.domain.model.ConsentRecord;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.model.vo.ConsentScopeType;
import com.agricontract.user.domain.repository.ConsentRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * checkConsentInternal (design §12): "is it granted right now?", asked right before acting. A PLATFORM consent belongs
 * to one person and the check names no user, so it is refused (400).
 */
@Service
@RequiredArgsConstructor
public class CheckConsentsUseCaseImpl implements CheckConsentsUseCase {

    private record Key(ConsentCode code, String scopeId) {
    }

    private final ConsentRecordRepository consents;

    @Override
    public List<ConsentStateResponse> execute(List<ConsentCheckQuery> checks) {
        List<Key> asked = checks.stream().map(check -> {
            if (check.scopeType() == ConsentScopeType.PLATFORM) {
                throw new IllegalArgumentException("A PLATFORM consent belongs to one person and cannot be checked here");
            }
            return new Key(check.code(), check.code().requireScope(check.scopeType(), check.scopeId()));
        }).toList();
        Map<Key, ConsentRecord> current = consents.findCurrentByScopeIds(
                        asked.stream().map(Key::scopeId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(record -> new Key(record.code(), record.scopeId()), Function.identity()));
        return asked.stream().map(key -> {
            ConsentRecord record = current.get(key);
            return record == null ? ConsentStateResponse.neverGiven(key.code(), key.scopeId())
                    : ConsentStateResponse.from(record);
        }).toList();
    }
}
