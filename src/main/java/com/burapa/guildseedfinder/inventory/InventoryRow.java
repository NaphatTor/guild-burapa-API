package com.burapa.guildseedfinder.inventory;

import com.burapa.guildseedfinder.member.MemberSummary;

import java.util.List;

public record InventoryRow(String flowerId, String name, List<MemberSummary> owners) {}
