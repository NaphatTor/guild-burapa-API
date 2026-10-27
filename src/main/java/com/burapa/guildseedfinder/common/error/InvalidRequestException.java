package com.burapa.guildseedfinder.common.error;

public class InvalidRequestException extends RuntimeException {
    public InvalidRequestException() { super("Request is invalid."); }
}
