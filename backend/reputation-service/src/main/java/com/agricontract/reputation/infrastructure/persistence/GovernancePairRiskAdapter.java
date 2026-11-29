package com.agricontract.reputation.infrastructure.persistence;

import com.agricontract.reputation.application.port.GovernanceActionStore.Page;
import com.agricontract.reputation.application.port.PairRiskState;
import com.agricontract.reputation.application.port.PairRiskStore;
import com.agricontract.reputation.application.port.PairRiskStore.ElevatedPair;
import com.agricontract.reputation.application.port.PairRiskStore.PairId;
import com.agricontract.reputation.application.port.TransactionRunner;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions.Conflict;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class GovernancePairRiskAdapter implements PairRiskState {
    private final PairRiskStore store;
    private final TransactionRunner transactions;
    private final NamedParameterJdbcTemplate jdbc;

    public GovernancePairRiskAdapter(PairRiskStore store, TransactionRunner transactions, NamedParameterJdbcTemplate jdbc) {
        this.store = store;
        this.transactions = transactions;
        this.jdbc = jdbc;
    }

    @Override
    public Pair requireElevated(UUID buyerId, UUID sellerId) {
        return store.findElevatedForUpdate(new PairId(buyerId, sellerId))
                .map(row -> toPair(row, pendingIds(List.of(row)).get(key(row)))).orElseGet(() -> {
                    // A known NORMAL pair is a frozen 409; only an unknown pair is 404.
                    var known = jdbc.queryForList("SELECT buyer_id FROM pair_risk_state WHERE buyer_id=:buyer AND seller_id=:seller",
                            Map.of("buyer", buyerId.toString(), "seller", sellerId.toString()), String.class);
                    if (!known.isEmpty()) throw new Conflict("Pair is no longer elevated");
                    return null;
                });
    }

    @Override
    public void clear(UUID buyerId, UUID sellerId) {
        if (!store.clearByGovernance(new PairId(buyerId, sellerId))) throw new Conflict("Pair is no longer elevated");
    }

    @Override
    public Page<Pair> listElevated(int page, int size) {
        return transactions.inRepeatableReadOnlyTransaction(() -> {
            var rows = store.listElevated(page, size);
            var pending = pendingIds(rows.content());
            var content = rows.content().stream().map(row -> toPair(row, pending.get(key(row)))).toList();
            return new Page<>(content, page, size, rows.totalElements());
        });
    }

    private Map<String, UUID> pendingIds(List<ElevatedPair> rows) {
        if (rows.isEmpty()) return Map.of();
        return jdbc.query("""
                SELECT pending_pair_key, request_id
                FROM governance_action_request WHERE pending_pair_key IN (:keys)
                """, Map.of("keys", rows.stream().map(GovernancePairRiskAdapter::key).toList()), result -> {
            Map<String, UUID> pending = new HashMap<>();
            while (result.next()) pending.put(result.getString("pending_pair_key"), UUID.fromString(result.getString("request_id")));
            return pending;
        });
    }

    private static String key(ElevatedPair row) {
        return row.pair().buyerId() + ":" + row.pair().sellerId();
    }

    private static Pair toPair(ElevatedPair row, UUID pending) {
        return new Pair(row.pair().buyerId(), row.pair().sellerId(), row.firstDetectedAt(), row.lastDetectedAt(),
                row.reviewDueAt(), row.contractCount(), pending);
    }
}
