package com.burapa.guildseedfinder.common.error;

public class DataUnavailableException extends RuntimeException {
    public DataUnavailableException() { super("Firestore data is unavailable."); }
}
