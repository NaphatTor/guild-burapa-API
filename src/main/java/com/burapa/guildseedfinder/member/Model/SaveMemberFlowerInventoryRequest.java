package com.burapa.guildseedfinder.member.Model;

import java.util.List;

public record SaveMemberFlowerInventoryRequest(Long expectedVersion, List<String> flowerIds) {}
