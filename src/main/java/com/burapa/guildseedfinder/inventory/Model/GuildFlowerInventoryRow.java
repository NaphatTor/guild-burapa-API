package com.burapa.guildseedfinder.inventory.Model;

import com.burapa.guildseedfinder.member.Model.MemberSummary;

import java.util.List;

public record GuildFlowerInventoryRow(String flowerId, String name, List<MemberSummary> owners) {}
