package com.burapa.guildseedfinder.common.error;

public enum ApiErrorCode {
    AUTHENTICATION_REQUIRED("Authentication is required."),
    ACCESS_DENIED("Access is denied."),
    INVALID_REQUEST("Request is invalid."),
    NOT_FOUND("Resource was not found."),
    CONFLICT("Resource already exists or changed."),
    DATA_UNAVAILABLE("The data service is unavailable."),
    METHOD_NOT_ALLOWED("The request method is not supported."),
    UNSUPPORTED_MEDIA_TYPE("The request content type is not supported."),
    INTERNAL_ERROR("An unexpected error occurred.");

    private final String message;

    /**
     * เก็บข้อความประจำรหัสข้อผิดพลาด
     *
     * @param message ค่า message ชนิด String ที่เมธอดรับมา
     */
    ApiErrorCode(String message) { this.message = message; }
    /**
     * คืนข้อความประจำรหัสข้อผิดพลาด
     *
     * @return ข้อความ
     */
    public String message() { return message; }
}
