package com.burapa.guildseedfinder.common.error;

import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.io.IOException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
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

    @ExceptionHandler({ResourceNotFoundException.class, NoResourceFoundException.class})
    public void notFound(HttpServletResponse response) throws IOException {
        errors.write(response, 404, ApiErrorCode.NOT_FOUND);
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    public void badParameter(HttpServletResponse response) throws IOException {
        errors.write(response, 400, ApiErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public void methodNotAllowed(HttpServletResponse response) throws IOException {
        errors.write(response, 405, ApiErrorCode.METHOD_NOT_ALLOWED);
    }

    @ExceptionHandler({HttpMediaTypeNotSupportedException.class, HttpMediaTypeNotAcceptableException.class})
    public void unsupportedMedia(HttpServletResponse response) throws IOException {
        errors.write(response, 415, ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    // Same envelopes the security filter chain writes, so a controller-level denial is not swallowed by the catch-all below.
    @ExceptionHandler(AccessDeniedException.class)
    public void accessDenied(HttpServletResponse response) throws IOException {
        errors.write(response, 403, ApiErrorCode.ACCESS_DENIED);
    }

    @ExceptionHandler(AuthenticationException.class)
    public void authenticationRequired(HttpServletResponse response) throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        errors.write(response, 401, ApiErrorCode.AUTHENTICATION_REQUIRED);
    }

    @ExceptionHandler(Exception.class)
    public void unexpected(Exception exception, HttpServletResponse response) throws IOException {
        // Log only the type: messages may carry document contents or tokens. Never echo any detail to the client.
        log.error("Unhandled API failure: {}", exception.getClass().getName());
        errors.write(response, 500, ApiErrorCode.INTERNAL_ERROR);
    }
}
