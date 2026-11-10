package com.burapa.guildseedfinder.member.Model;

import java.util.List;

public record SaveSeedsRequest(Long expectedVersion, List<String> flowerIds) {}
