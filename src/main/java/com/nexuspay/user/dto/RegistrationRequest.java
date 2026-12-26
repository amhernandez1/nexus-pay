package com.nexuspay.user.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.nexuspay.user.entity.User;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegistrationRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String password
) {
    public RegistrationRequest {
        if (email != null) {
            email = User.normalizeEmail(email);
        }
    }

    @Override
    public String toString() {
        return "RegistrationRequest[redacted]";
    }
}
