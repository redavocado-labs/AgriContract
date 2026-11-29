package com.agricontract.product.application.usecase;

import com.agricontract.product.application.port.JsonCodec;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.domain.model.vo.PlotWriteOperation;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotWriteKeyRepository;
import com.agricontract.product.domain.repository.PlotWriteKeyRepository.StoredWrite;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;

/**
 * Idempotency-Key of registerPlot and updatePlot (D113). One key space per seller across both operations. The first
 * successful answer is stored in the transaction of its plot writes; a repeat of the same request gets that answer
 * back as it was, even if the plots changed since. The key used for another operation, plot or body is 409
 * IDEMPOTENCY_KEY_REUSED. A refused request stores nothing, so the key stays free.
 */
@Component
@RequiredArgsConstructor
class PlotWriteKeys {

    static final int MAX_KEY_LENGTH = 255;

    private final PlotWriteKeyRepository repository;
    private final JsonCodec json;
    private final Clock clock;

    static void requireValid(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("Idempotency-Key must be 1 to " + MAX_KEY_LENGTH + " characters");
        }
    }

    /** The stored answer for this request, if the key was used for it; 409 when it was used for another one. */
    <T> Optional<T> replay(String sellerId, String idempotencyKey, Request request, Class<T> type) {
        Optional<StoredWrite> stored = repository.find(sellerId, idempotencyKey);
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        StoredWrite write = stored.get();
        if (write.operation() != request.operation()
                || !Objects.equals(write.target(), request.target())
                || !write.requestFingerprint().equals(request.fingerprint())) {
            throw new IdempotencyKeyReusedException();
        }
        return Optional.of(json.read(write.responseBody(), type));
    }

    /** In the transaction of the plot writes; a concurrent use of the same key is WriteConflictException. */
    void record(String sellerId, String idempotencyKey, Request request, int status, Object body) {
        repository.record(sellerId, idempotencyKey, new StoredWrite(request.operation(), request.target(),
                request.fingerprint(), status, json.write(body)), clock.instant());
    }

    /** What a key is bound to: the operation, its target plot (updatePlot only) and the body. */
    record Request(PlotWriteOperation operation, RegistryEntryId target, String fingerprint) {

        static Builder of(PlotWriteOperation operation, RegistryEntryId target, String inputKind) {
            return new Builder(operation, target).field(inputKind);
        }
    }

    /** SHA-256 over the operation, the target and each body field, every one length-prefixed. */
    static final class Builder {
        private final PlotWriteOperation operation;
        private final RegistryEntryId target;
        private final MessageDigest digest;

        private Builder(PlotWriteOperation operation, RegistryEntryId target) {
            this.operation = operation;
            this.target = target;
            try {
                this.digest = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 not available", e);
            }
            field(operation.name());
            field(target == null ? null : target.value());
        }

        Builder field(Object value) {
            if (value == null) {
                return bytes(null);
            }
            // 1.5 and 1.50 are the same area
            String text = value instanceof BigDecimal d ? d.stripTrailingZeros().toPlainString() : value.toString();
            return bytes(text.getBytes(StandardCharsets.UTF_8));
        }

        Builder bytes(byte[] value) {
            if (value == null) {
                digest.update((byte) 0);
                return this;
            }
            digest.update((byte) 1);
            digest.update(Integer.toString(value.length).getBytes(StandardCharsets.US_ASCII));
            digest.update((byte) ':');
            digest.update(value);
            return this;
        }

        Request build() {
            return new Request(operation, target, HexFormat.of().formatHex(digest.digest()));
        }
    }
}
