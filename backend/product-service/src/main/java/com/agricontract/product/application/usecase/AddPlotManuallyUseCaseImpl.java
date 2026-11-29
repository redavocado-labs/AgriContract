package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.AddPlotRequest;
import com.agricontract.product.application.dto.PlotResponse;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.application.usecase.PlotWriteKeys.Request;
import com.agricontract.product.common.exception.DuplicatePlotHouseholdException;
import com.agricontract.product.common.exception.PlotLabelExistsException;
import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.PlotGeometry;
import com.agricontract.product.domain.model.vo.PlotSource;
import com.agricontract.product.domain.model.vo.PlotWriteOperation;
import com.agricontract.product.domain.service.PlotGeometries;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * registerPlot with a manual pin. The plot and its Idempotency-Key commit together (D113); a repeat of the request
 * gets the first answer back, never PLOT_LABEL_EXISTS for the plot it created.
 */
@Service
@RequiredArgsConstructor
public class AddPlotManuallyUseCaseImpl implements AddPlotManuallyUseCase {

    static final int CREATED = 201;

    private final PlotRegistrar plotRegistrar;
    private final PlotWriteKeys writeKeys;
    private final TransactionRunner transactionRunner;

    @Override
    public PlotResponse execute(String sellerId, String idempotencyKey, AddPlotRequest request) {
        PlotWriteKeys.requireValid(idempotencyKey);
        Request key = fingerprint(request);
        Optional<PlotResponse> replayed = writeKeys.replay(sellerId, idempotencyKey, key, PlotResponse.class);
        if (replayed.isPresent()) {
            return replayed.get();
        }
        PlotGeometry geometry = PlotGeometries.point(request.longitude(), request.latitude(), request.areaHectares());

        Created created;
        try {
            created = transactionRunner.inTransaction(() -> {
                PlotRegistryEntry entry = plotRegistrar.create(sellerId, request.householdLabel(), geometry,
                        PlotSource.MANUAL_PIN, request.accuracyMeters(), request.declaredProvince());
                PlotResponse body = PlotResponse.from(entry);
                writeKeys.record(sellerId, idempotencyKey, key, CREATED, body);
                return new Created(entry, body);
            });
        } catch (PlotLabelExistsException | DuplicatePlotHouseholdException | WriteConflictException e) {
            // the same request with this key may have committed meanwhile: its answer, not the conflict
            Optional<PlotResponse> concurrent = writeKeys.replay(sellerId, idempotencyKey, key, PlotResponse.class);
            if (concurrent.isPresent()) {
                return concurrent.get();
            }
            if (e instanceof DuplicatePlotHouseholdException) {
                throw new PlotLabelExistsException(PlotRegistryEntry.normalizeLabel(request.householdLabel()));
            }
            throw e;
        }
        plotRegistrar.checkNewShape(created.entry());
        return created.body();
    }

    private static Request fingerprint(AddPlotRequest request) {
        return Request.of(PlotWriteOperation.REGISTER_PLOT, null, "PIN")
                .field(request.householdLabel())
                .field(request.latitude())
                .field(request.longitude())
                .field(request.areaHectares())
                .field(request.accuracyMeters())
                .field(request.declaredProvince())
                .build();
    }

    private record Created(PlotRegistryEntry entry, PlotResponse body) {
    }
}
