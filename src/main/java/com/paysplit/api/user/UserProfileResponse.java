package com.paysplit.api.user;

import java.time.Instant;
import java.util.UUID;

public record UserProfileResponse(UUID id, String accountId, String fullName, String email, String phone,
        String countryCode, String currency, String employerName, boolean emailVerified, String role,
        Instant createdAt, String profilePhotoUrl) {
    public static UserProfileResponse from(AppUser user) {
        return new UserProfileResponse(user.getId(), user.getAccountId(), user.getFullName(), user.getEmail(),
                user.getPhone(), user.getCountryCode(), user.getCurrency(),
                user.getEmployerName(), user.isEmailVerified(), user.getRole(), user.getCreatedAt(),
                user.getProfilePhotoFilename() == null ? null : "/api/v1/profile/photo");
    }
}
