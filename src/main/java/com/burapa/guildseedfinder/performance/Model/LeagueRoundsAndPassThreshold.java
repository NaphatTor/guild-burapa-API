package com.burapa.guildseedfinder.performance.Model;

import java.util.List;

/** Round list and threshold only, for screens that show one member and need no other members' scores. */
public record LeagueRoundsAndPassThreshold(int passThreshold, List<CompetitionRound> rounds) {}
