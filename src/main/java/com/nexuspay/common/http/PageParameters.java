package com.nexuspay.common.http;

import com.nexuspay.common.dto.ApiError;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

public final class PageParameters {

    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;
    private static final Set<String> PARAMETERS = Set.of("page", "size");

    private PageParameters() {
    }

    public static ResponseEntity<?> respond(MultiValueMap<String, String> parameters,
                                            Function<PageRequest, ?> query) {
        if (!PARAMETERS.containsAll(parameters.keySet())) {
            return invalidParameter(parameters.containsKey("sort") ? "sort" : "parameters",
                    "Solo se admiten los parámetros page y size.");
        }
        int size = parseParameter(parameters.get("size"), DEFAULT_SIZE);
        if (size < 1 || size > MAX_SIZE) {
            return invalidParameter("size", "El tamaño debe ser un entero entre 1 y 100.");
        }
        int page = parseParameter(parameters.get("page"), 0);
        // JPA representa el desplazamiento de la consulta con un entero de 32 bits.
        if (page < 0 || (long) page * size > Integer.MAX_VALUE) {
            return invalidParameter("page", "La página debe ser un entero no negativo dentro del rango admitido.");
        }
        return ResponseEntity.ok(query.apply(PageRequest.of(page, size)));
    }

    private static int parseParameter(List<String> values, int defaultValue) {
        if (values == null) {
            return defaultValue;
        }
        if (values.size() != 1 || !values.getFirst().matches("[0-9]+")) {
            return -1;
        }
        try {
            return Integer.parseInt(values.getFirst());
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    private static ResponseEntity<ApiError> invalidParameter(String field, String message) {
        return ResponseEntity.badRequest().body(new ApiError("INVALID_INPUT", message, List.of(field)));
    }
}
