package com.burapa.guildseedfinder.common.error;

public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException() { super("Resource was not found."); }
}
