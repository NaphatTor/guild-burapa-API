package com.burapa.guildseedfinder.performance.Model;

/**
 * A cumulative donation total as reported on {@code recordedOn} (yyyy-MM-dd). Each value already includes every earlier
 * donation, so totals from different dates must never be added together.
 */
public record DonationRecord(long total, String recordedOn) {}
