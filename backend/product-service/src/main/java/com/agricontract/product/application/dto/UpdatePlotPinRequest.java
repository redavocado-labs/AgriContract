package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.Province;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * updatePlot with a manual pin (D111): the same body as registerPlot's pin. The household label is optional and, when
 * sent, must be the plot's own (D113); it is never changed.
 */
public record UpdatePlotPinRequest(
        @Size(max = 255) String householdLabel,
        @NotNull Double latitude,
        @NotNull Double longitude,
        @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal areaHectares,
        @DecimalMin("0") BigDecimal accuracyMeters,
        @NotNull Province declaredProvince
) {
    // geometryType and source are decided by the server, never sent by the client
    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
