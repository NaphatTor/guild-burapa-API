package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.ScoreChangeAction;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;
import com.burapa.guildseedfinder.performance.Model.ScoreValue;

import java.util.Objects;

/** Pure rules for score history entries (no Firestore). */
final class LeagueScoreChangeClassifier {
    /** ซ่อน constructor เพราะเป็นคลาส utility */
    private LeagueScoreChangeClassifier() {}

    /**
     * ค่าที่จะเขียน: kind null = ล้างกลับเป็นยังไม่บันทึก
     *
     * @param write ค่า write ชนิด LeaguePerformanceRequestValidator.ScoreWrite ที่เมธอดรับมา
     * @return ค่าชนิด ScoreValue
     */
    static ScoreValue after(LeaguePerformanceRequestValidator.ScoreWrite write) {
        return write.kind() == null ? null : new ScoreValue(write.kind(), write.kind() == ScoreKind.SCORE ? write.score() : null);
    }

    /**
     * ชนิดการเปลี่ยนแปลง หรือ null เมื่อค่าเหมือนเดิม (บันทึกค่าซ้ำ/ล้างรายการที่ยังไม่ได้บันทึก) ซึ่งไม่ต้องเขียนอะไรเลย
     *
     * @param before ค่า before ชนิด ScoreValue ที่เมธอดรับมา
     * @param after ค่า after ชนิด ScoreValue ที่เมธอดรับมา
     * @return ค่าชนิด ScoreChangeAction
     */
    static ScoreChangeAction action(ScoreValue before, ScoreValue after) {
        if (Objects.equals(before, after)) return null;
        if (before == null) return ScoreChangeAction.RECORD;
        if (after == null) return ScoreChangeAction.CLEAR;
        if (before.kind() == ScoreKind.SCORE && after.kind() == ScoreKind.SCORE) return ScoreChangeAction.SCORE_CHANGE;
        return ScoreChangeAction.STATUS_CHANGE;
    }
}
