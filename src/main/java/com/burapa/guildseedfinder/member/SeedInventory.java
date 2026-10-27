package com.burapa.guildseedfinder.member;

import java.util.List;

public record SeedInventory(String memberId, long seedVersion, List<String> flowerIds) {}
