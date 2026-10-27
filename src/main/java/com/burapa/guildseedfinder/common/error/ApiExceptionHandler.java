package com.burapa.guildseedfinder.common.error;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.io.IOException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private final ApiErrorWriter errors;

    public ApiExceptionHandler(ApiErrorWriter errors) { this.errors = errors; }

    @ExceptionHandler(DataUnavailableException.class)
    public void dataUnavailable(HttpServletResponse response) throws IOException {
        errors.write(response, 503, ApiErrorCode.DATA_UNAVAILABLE);
    }

    @ExceptionHandler(InvalidRequestException.class)
    public void invalidRequest(HttpServletResponse response) throws IOException {
        errors.write(response, 400, ApiErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public void malformedJson(HttpServletResponse response) throws IOException {
        errors.write(response, 400, ApiErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(ConflictException.class)
    public void conflict(HttpServletResponse response) throws IOException {
        errors.write(response, 409, ApiErrorCode.CONFLICT);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public void notFound(HttpServletResponse response) throws IOException {
        errors.write(response, 404, ApiErrorCode.NOT_FOUND);
    }
}
