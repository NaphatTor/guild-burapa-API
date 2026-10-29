package com.burapa.guildseedfinder.flower;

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

    /** ทำชื่อดอกไม้ให้เป็นรูปแบบมาตรฐาน (NFC, ตัดช่องว่าง, ตัวพิมพ์เล็ก) ชื่อว่างหรือยาวเกิน 100 จะ error */
    public static String normalize(String raw) {
        if (raw == null) throw new InvalidRequestException();
        String normalized = Normalizer.normalize(raw, Normalizer.Form.NFC)
                .strip().replaceAll("(?U)\\s+", " ").toLowerCase(Locale.ROOT);
        if (normalized.isBlank() || normalized.length() > 100) throw new InvalidRequestException();
        return normalized;
    }

    /** สร้าง id ของดอกไม้จากชื่อที่ normalize แล้วด้วย SHA-256 แบบ Base64 URL-safe */
    public static String id(String normalized) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable.");
        }
    }
}
