package com.burapa.guildseedfinder.member.Model;

import java.util.List;

public record MemberFlowerInventory(String memberId, long seedVersion, List<String> flowerIds) {}
