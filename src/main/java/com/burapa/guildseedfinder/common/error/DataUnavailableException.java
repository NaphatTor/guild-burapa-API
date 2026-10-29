package com.burapa.guildseedfinder.common.error;

public class DataUnavailableException extends RuntimeException {
    /** สร้าง exception พร้อมข้อความคงที่ */
    public DataUnavailableException() { super("Firestore data is unavailable."); }
}
