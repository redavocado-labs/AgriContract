package com.agricontract.product.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** suspendListing / unsuspendListing body (D158): the reason is required both ways. */
public record ModerateListingRequest(@NotBlank @Size(max = 500) String reason) {
}
