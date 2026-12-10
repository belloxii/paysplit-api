package com.paysplit.api.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UserProfileRequest(
        @NotBlank @Size(max = 120) String fullName,
        @Size(max = 30) String phone,
        @NotBlank @Pattern(regexp = "[A-Z]{2}") String countryCode,
        @NotBlank @Pattern(regexp = "[A-Z]{3}") String currency,
        @Size(max = 160) String employerName
) {}
