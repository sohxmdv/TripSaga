package com.tripsaga.booking;

/** The four forward steps of the saga, in order. Only the first three have a compensation. */
public enum StepName {
    FLIGHT("Flight reservation"),
    HOTEL("Hotel reservation"),
    PAYMENT("Payment"),
    CONFIRM("Confirmation");

    private final String label;

    StepName(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
