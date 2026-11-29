package com.agricontract.product.application.usecase;

import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.common.exception.PlotNotFoundException;
import com.agricontract.product.common.exception.PlotUnderReviewException;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.vo.RegistryEntryId;
import com.agricontract.product.domain.repository.PlotRegistryRepository;
import com.agricontract.product.domain.repository.PlotReviewRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * deletePlot (design §2.3c, D113): soft delete under the plot's row lock, refused while a review is open so a review
 * cannot be escaped by deleting. Listings keep their copy and the plot's history stays.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeletePlotUseCaseImpl implements DeletePlotUseCase {

    private final PlotRegistryRepository plotRegistryRepository;
    private final PlotReviewRepository plotReviewRepository;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public void execute(String sellerId, String registryEntryId) {
        RegistryEntryId id = new RegistryEntryId(registryEntryId);
        transactionRunner.inTransaction(() -> {
            PlotRegistryEntry plot = plotRegistryRepository.lockById(id)
                    .filter(p -> p.isOwnedBy(sellerId) && !p.isDeleted())
                    .orElseThrow(() -> new PlotNotFoundException(registryEntryId));
            if (plotReviewRepository.findOpenFor(id).isPresent()) {
                throw new PlotUnderReviewException(registryEntryId);
            }
            plot.delete(clock.instant());
            plotRegistryRepository.update(plot);
        });
        log.info("event=plot_deleted plotId={}", registryEntryId);
    }
}
