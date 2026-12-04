package com.burapa.guildseedfinder.flower.Model;

import com.burapa.guildseedfinder.common.error.InvalidRequestException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.Base64;
import java.util.Locale;

public final class FlowerName {
    /** constructor แบบ private เพื่อไม่ให้สร้าง instance (เป็น utility class) */
    private FlowerName() {}

    /**
     * ทำชื่อดอกไม้ให้เป็นรูปแบบมาตรฐาน (NFC, ตัดช่องว่าง, ตัวพิมพ์เล็ก) ชื่อว่างหรือยาวเกิน 100 จะ error
     *
     * @param raw ค่า raw ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    public static String normalize(String raw) {
        if (raw == null) throw new InvalidRequestException();
        String normalized = display(raw).toLowerCase(Locale.ROOT);
        if (normalized.isBlank() || normalized.codePointCount(0, normalized.length()) > 100) throw new InvalidRequestException();
        return normalized;
    }

    /**
     * ชื่อสำหรับแสดง: NFC, แทนที่ช่องว่างทุกชนิดรวม NBSP เป็นช่องว่างเดียวก่อน แล้วค่อยตัดขอบ (ลำดับนี้ทำให้ NBSP นำหน้าไม่หลงเหลือ)
     *
     * @param raw ค่า raw ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    public static String display(String raw) {
        if (raw == null) throw new InvalidRequestException();
        return stripInvisible(Normalizer.normalize(raw, Normalizer.Form.NFC)).replaceAll("(?U)\\s+", " ").strip();
    }

    /**
     * ตัดอักขระควบคุม (NUL, BEL ฯลฯ ที่ไม่ใช่ช่องว่าง) และอักขระจัดรูปที่มองไม่เห็น (U+200B, BOM ฯลฯ) ออก เก็บ ZWJ/ZWNJ ไว้เพราะ emoji ประกอบและบางอักษรต้องใช้
     *
     * @param text ค่า text ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    public static String stripInvisible(String text) {
        // A lone surrogate is not valid UTF-16 text: UTF-8 would silently turn it into U+FFFD and make different names collide.
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isHighSurrogate(ch) && i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))) { i++; continue; }
            if (Character.isSurrogate(ch)) throw new InvalidRequestException();
        }
        StringBuilder out = new StringBuilder(text.length());
        text.codePoints().forEach(cp -> {
            boolean control = Character.isISOControl(cp) && !Character.isWhitespace(cp);
            boolean format = Character.getType(cp) == Character.FORMAT && cp != 0x200C && cp != 0x200D;
            if (!control && !format) out.appendCodePoint(cp);
        });
        return out.toString();
    }

    /**
     * สร้าง id ของดอกไม้จากชื่อที่ normalize แล้วด้วย SHA-256 แบบ Base64 URL-safe
     *
     * @param normalized ค่า normalized ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    public static String id(String normalized) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable.");
        }
    }
}
