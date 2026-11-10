package com.burapa.guildseedfinder.performance;

/** Stable entry point for the performance import command. */
public final class PerformanceImportCli {
    private PerformanceImportCli() {}

    public static void main(String[] args) {
        com.burapa.guildseedfinder.performance.service.PerformanceImportCli.main(args);
    }
}
