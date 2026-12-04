package com.tripsaga.booking;

/** Internal signal that a forward saga step failed and compensation must start. */
class SagaStepFailedException extends RuntimeException {

    private final FailureType type;

    SagaStepFailedException(FailureType type, String reason) {
        super(reason);
        this.type = type;
    }

    FailureType getType() {
        return type;
    }
}
