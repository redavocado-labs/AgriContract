package com.agricontract.product.application.usecase;

/** deletePlot (D113): soft delete of one of the seller's plots. */
public interface DeletePlotUseCase {
    void execute(String sellerId, String registryEntryId);
}
