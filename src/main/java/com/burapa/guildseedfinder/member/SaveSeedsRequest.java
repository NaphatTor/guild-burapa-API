package com.burapa.guildseedfinder.member;

import java.util.List;

public record SaveSeedsRequest(Long expectedVersion, List<String> flowerIds) {}
