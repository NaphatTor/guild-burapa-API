package com.burapa.guildseedfinder.common.error;

public class ConflictException extends RuntimeException {
    /** สร้าง exception พร้อมข้อความคงที่ */
    public ConflictException() { super("Resource already exists or changed."); }
}
