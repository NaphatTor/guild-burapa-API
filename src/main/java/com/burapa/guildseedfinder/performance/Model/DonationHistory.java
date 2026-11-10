package com.burapa.guildseedfinder.performance.Model;

import java.util.List;

/** Latest cumulative total plus every recorded update, newest first. */
public record DonationHistory(String memberId, DonationRecord latest, List<DonationRecord> updates) {}
