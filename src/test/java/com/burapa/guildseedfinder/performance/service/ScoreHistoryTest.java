package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.ScoreChangeAction;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;
import com.burapa.guildseedfinder.performance.Model.ScoreValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScoreHistoryTest {
    static final ScoreValue ZERO = new ScoreValue(ScoreKind.SCORE, 0);
    static final ScoreValue FIVE = new ScoreValue(ScoreKind.SCORE, 500);
    static final ScoreValue NO_SCORE = new ScoreValue(ScoreKind.NO_SCORE, null);

    /** ทดสอบกรณี everyKindOfChangeIsNamedAndARepeatIsNotAChange */
    @Test
    void everyKindOfChangeIsNamedAndARepeatIsNotAChange() {
        assertEquals(ScoreChangeAction.RECORD, ScoreHistory.action(null, ZERO));
        assertEquals(ScoreChangeAction.SCORE_CHANGE, ScoreHistory.action(ZERO, FIVE));
        assertEquals(ScoreChangeAction.STATUS_CHANGE, ScoreHistory.action(FIVE, NO_SCORE));
        assertEquals(ScoreChangeAction.STATUS_CHANGE, ScoreHistory.action(NO_SCORE, new ScoreValue(ScoreKind.ABSENT, null)));
        assertEquals(ScoreChangeAction.CLEAR, ScoreHistory.action(ZERO, null));
        assertNull(ScoreHistory.action(FIVE, new ScoreValue(ScoreKind.SCORE, 500)));
        assertNull(ScoreHistory.action(null, null), "clearing a member who was never recorded changes nothing");
        assertEquals(ScoreChangeAction.STATUS_CHANGE, ScoreHistory.action(new ScoreValue(null, null), ZERO), "unreadable old value");
    }

    /** ทดสอบกรณี writesMapToTheValueTheyStore */
    @Test
    void writesMapToTheValueTheyStore() {
        assertEquals(ZERO, ScoreHistory.after(new PerformanceRequests.ScoreWrite("m", ScoreKind.SCORE, 0)));
        assertEquals(NO_SCORE, ScoreHistory.after(new PerformanceRequests.ScoreWrite("m", ScoreKind.NO_SCORE, null)));
        assertNull(ScoreHistory.after(new PerformanceRequests.ScoreWrite("m", null, null)));
    }
}
