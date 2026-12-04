package com.tripsaga.booking;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;

/**
 * Turns a failed remote call into a failure type and a short, readable description.
 * Rule: HTTP 409 means the other service refused for a business reason (sold out).
 * Anything else (status -1 = timeout or connection error, 5xx, unexpected 4xx) is technical.
 */
final class RemoteErrors {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private RemoteErrors() {
    }

    static FailureType classify(Exception e) {
        if (e instanceof FeignException fe && fe.status() == 409) {
            return FailureType.BUSINESS;
        }
        return FailureType.TECHNICAL;
    }

    /** True for errors that may go away if the call is repeated: no response, or a 5xx. */
    static boolean isTransient(Exception e) {
        if (e instanceof FeignException fe) {
            return fe.status() == -1 || fe.status() >= 500;
        }
        return true;
    }

    static String describe(Exception e) {
        if (e instanceof FeignException fe) {
            if (fe.status() == -1) {
                Throwable cause = fe.getCause() != null ? fe.getCause() : fe;
                return "no response (timeout or connection error: " + cause.getClass().getSimpleName() + ")";
            }
            String message = messageFromBody(fe);
            return "HTTP " + fe.status() + (message != null ? " - " + message : "");
        }
        return "unexpected error: " + e.getClass().getSimpleName();
    }

    /** Reads "message" from the {status, message} error body the services return, if present. */
    private static String messageFromBody(FeignException fe) {
        try {
            String body = fe.contentUTF8();
            if (body == null || body.isBlank()) {
                return null;
            }
            JsonNode node = MAPPER.readTree(body);
            JsonNode message = node.get("message");
            return message != null && message.isTextual() ? message.asText() : null;
        } catch (Exception ignored) {
            return null;
        }
    }
}
