package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.ScoreChangeAction;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;
import com.burapa.guildseedfinder.performance.Model.ScoreValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LeagueScoreChangeClassifierTest {
    static final ScoreValue ZERO = new ScoreValue(ScoreKind.SCORE, 0);
    static final ScoreValue FIVE = new ScoreValue(ScoreKind.SCORE, 500);
    static final ScoreValue NO_SCORE = new ScoreValue(ScoreKind.NO_SCORE, null);

    /** ทดสอบกรณี everyKindOfChangeIsNamedAndARepeatIsNotAChange */
    @Test
    void everyKindOfChangeIsNamedAndARepeatIsNotAChange() {
        assertEquals(ScoreChangeAction.RECORD, LeagueScoreChangeClassifier.action(null, ZERO));
        assertEquals(ScoreChangeAction.SCORE_CHANGE, LeagueScoreChangeClassifier.action(ZERO, FIVE));
        assertEquals(ScoreChangeAction.STATUS_CHANGE, LeagueScoreChangeClassifier.action(FIVE, NO_SCORE));
        assertEquals(ScoreChangeAction.STATUS_CHANGE, LeagueScoreChangeClassifier.action(NO_SCORE, new ScoreValue(ScoreKind.ABSENT, null)));
        assertEquals(ScoreChangeAction.CLEAR, LeagueScoreChangeClassifier.action(ZERO, null));
        assertNull(LeagueScoreChangeClassifier.action(FIVE, new ScoreValue(ScoreKind.SCORE, 500)));
        assertNull(LeagueScoreChangeClassifier.action(null, null), "clearing a member who was never recorded changes nothing");
        assertEquals(ScoreChangeAction.STATUS_CHANGE, LeagueScoreChangeClassifier.action(new ScoreValue(null, null), ZERO), "unreadable old value");
    }

    /** ทดสอบกรณี writesMapToTheValueTheyStore */
    @Test
    void writesMapToTheValueTheyStore() {
        assertEquals(ZERO, LeagueScoreChangeClassifier.after(new LeaguePerformanceRequestValidator.ScoreWrite("m", ScoreKind.SCORE, 0)));
        assertEquals(NO_SCORE, LeagueScoreChangeClassifier.after(new LeaguePerformanceRequestValidator.ScoreWrite("m", ScoreKind.NO_SCORE, null)));
        assertNull(LeagueScoreChangeClassifier.after(new LeaguePerformanceRequestValidator.ScoreWrite("m", null, null)));
    }
}
