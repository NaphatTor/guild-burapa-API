package com.burapa.guildseedfinder.common.error;

public class ResourceNotFoundException extends RuntimeException {
    /** สร้าง exception พร้อมข้อความคงที่ */
    public ResourceNotFoundException() { super("Resource was not found."); }
}
