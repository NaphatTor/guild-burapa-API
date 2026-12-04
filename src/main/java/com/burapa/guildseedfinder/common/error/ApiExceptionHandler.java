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

    /**
     * รับ ApiErrorWriter สำหรับเขียน response ข้อผิดพลาด
     *
     * @param errors ค่า errors ชนิด ApiErrorWriter ที่เมธอดรับมา
     */
    public ApiExceptionHandler(ApiErrorWriter errors) { this.errors = errors; }

    /**
     * ตอบ 503 เมื่อข้อมูลจาก Firestore ใช้ไม่ได้
     *
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     */
    @ExceptionHandler(DataUnavailableException.class)
    public void dataUnavailable(HttpServletResponse response) throws IOException {
        errors.write(response, 503, ApiErrorCode.DATA_UNAVAILABLE);
    }

    /**
     * ตอบ 400 เมื่อคำขอไม่ถูกต้อง
     *
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     */
    @ExceptionHandler(InvalidRequestException.class)
    public void invalidRequest(HttpServletResponse response) throws IOException {
        errors.write(response, 400, ApiErrorCode.INVALID_REQUEST);
    }

    /**
     * ตอบ 400 เมื่ออ่าน JSON ของคำขอไม่ได้
     *
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public void malformedJson(HttpServletResponse response) throws IOException {
        errors.write(response, 400, ApiErrorCode.INVALID_REQUEST);
    }

    /**
     * ตอบ 409 เมื่อข้อมูลซ้ำหรือถูกเปลี่ยนไปแล้ว
     *
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     */
    @ExceptionHandler(ConflictException.class)
    public void conflict(HttpServletResponse response) throws IOException {
        errors.write(response, 409, ApiErrorCode.CONFLICT);
    }

    /**
     * ตอบ 404 เมื่อไม่พบ resource
     *
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     */
    @ExceptionHandler({ResourceNotFoundException.class, NoResourceFoundException.class})
    public void notFound(HttpServletResponse response) throws IOException {
        errors.write(response, 404, ApiErrorCode.NOT_FOUND);
    }

    /**
     * ตอบ 400 เมื่อ parameter ผิดชนิดหรือขาดหายไป
     *
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     */
    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    public void badParameter(HttpServletResponse response) throws IOException {
        errors.write(response, 400, ApiErrorCode.INVALID_REQUEST);
    }

    /**
     * ตอบ 405 เมื่อใช้ HTTP method ที่ไม่รองรับ
     *
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public void methodNotAllowed(HttpServletResponse response) throws IOException {
        errors.write(response, 405, ApiErrorCode.METHOD_NOT_ALLOWED);
    }

    /**
     * ตอบ 415 เมื่อ content type ไม่รองรับ
     *
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     */
    @ExceptionHandler({HttpMediaTypeNotSupportedException.class, HttpMediaTypeNotAcceptableException.class})
    public void unsupportedMedia(HttpServletResponse response) throws IOException {
        errors.write(response, 415, ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    // Same envelopes the security filter chain writes, so a controller-level denial is not swallowed by the catch-all below.
    /**
     * จัดการงานใน accessDenied
     *
     * @param response ข้อมูล response ชนิด HttpServletResponse
     */
    @ExceptionHandler(AccessDeniedException.class)
    public void accessDenied(HttpServletResponse response) throws IOException {
        errors.write(response, 403, ApiErrorCode.ACCESS_DENIED);
    }

    /**
     * ตอบ 401 พร้อม header WWW-Authenticate: Bearer เมื่อยังไม่ยืนยันตัวตน
     *
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     */
    @ExceptionHandler(AuthenticationException.class)
    public void authenticationRequired(HttpServletResponse response) throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        errors.write(response, 401, ApiErrorCode.AUTHENTICATION_REQUIRED);
    }

    /**
     * ตอบ 500 สำหรับ error ที่ไม่คาดคิด และ log เฉพาะชื่อชนิดของ exception
     *
     * @param exception ข้อผิดพลาดที่ต้องจัดการ
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     */
    @ExceptionHandler(Exception.class)
    public void unexpected(Exception exception, HttpServletResponse response) throws IOException {
        // Log only the type: messages may carry document contents or tokens. Never echo any detail to the client.
        log.error("Unhandled API failure: {}", exception.getClass().getName());
        errors.write(response, 500, ApiErrorCode.INTERNAL_ERROR);
    }
}
