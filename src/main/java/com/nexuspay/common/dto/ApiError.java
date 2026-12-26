package com.nexuspay.common.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiError(String code, String message, List<String> fields) {

    public static final ApiError AUTHENTICATION_REQUIRED =
            new ApiError("AUTHENTICATION_REQUIRED", "Se requiere una sesión válida.");
    public static final ApiError INTERNAL_ERROR = new ApiError("INTERNAL_ERROR", "Ocurrió un error interno.");

    public ApiError(String code, String message) {
        this(code, message, List.of());
    }
}
