package com.agricontract.user.application.dto;

import java.util.UUID;

// null = unchanged; an empty province or about clears it.
public record UpdateMyProfileCommand(String userId, UUID idempotencyKey, String phone, String address,
                                     String province, String about) {
}
