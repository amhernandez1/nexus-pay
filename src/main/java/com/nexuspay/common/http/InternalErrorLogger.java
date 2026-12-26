package com.nexuspay.common.http;

import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;

import java.util.UUID;

public final class InternalErrorLogger {

    private static final Logger log = LoggerFactory.getLogger(InternalErrorLogger.class);

    private InternalErrorLogger() {
    }

    public static void logIncident(HttpServletResponse response, String operation, Exception failure) {
        String incidentId = UUID.randomUUID().toString();
        response.setHeader("X-Incident-Id", incidentId);
        Throwable cause = NestedExceptionUtils.getMostSpecificCause(failure);
        String origin = applicationFrame(cause);
        if (origin == null && cause != failure) {
            origin = applicationFrame(failure);
        }

        // Solo metadatos del código. Los mensajes y las trazas pueden contener entradas del cliente.
        log.error("incidentId={} status=500 operation={} exception={} cause={} origin={}",
                incidentId, operation, failure.getClass().getName(), cause.getClass().getName(),
                origin != null ? origin : "unknown");
    }

    private static String applicationFrame(Throwable cause) {
        for (StackTraceElement frame : cause.getStackTrace()) {
            if (frame.getClassName().startsWith("com.nexuspay.")) {
                return frame.getClassName() + "." + frame.getMethodName() + ":" + frame.getLineNumber();
            }
        }
        return null;
    }
}
