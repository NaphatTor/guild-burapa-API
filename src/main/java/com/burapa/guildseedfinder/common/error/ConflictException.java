package com.burapa.guildseedfinder.common.error;

public class ConflictException extends RuntimeException {
    public ConflictException() { super("Resource already exists or changed."); }
}
