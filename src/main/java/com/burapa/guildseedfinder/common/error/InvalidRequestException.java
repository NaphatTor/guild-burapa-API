package com.burapa.guildseedfinder.common.error;

public class InvalidRequestException extends RuntimeException {
    /** สร้าง exception พร้อมข้อความคงที่ */
    public InvalidRequestException() { super("Request is invalid."); }
}
