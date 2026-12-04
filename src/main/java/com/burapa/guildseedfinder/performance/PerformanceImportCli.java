package com.burapa.guildseedfinder.performance;

/** Stable entry point for the performance import command. */
public final class PerformanceImportCli {
    /** สร้าง PerformanceImportCli และเตรียมค่าที่คลาสนี้ใช้ */
    private PerformanceImportCli() {}

    /**
     * เริ่มเครื่องมือนำเข้าข้อมูลผลงานจากคำสั่งที่ผู้ใช้ป้อน
     *
     * @param args อาร์กิวเมนต์จากคำสั่งที่ใช้เรียกโปรแกรม
     */
    public static void main(String[] args) {
        com.burapa.guildseedfinder.performance.service.PerformanceImportCli.main(args);
    }
}
