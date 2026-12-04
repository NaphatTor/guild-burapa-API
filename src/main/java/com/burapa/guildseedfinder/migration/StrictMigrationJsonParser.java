package com.burapa.guildseedfinder.migration;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.io.IOException;

/** อ่าน JSON แบบ strict และปฏิเสธ key ซ้ำใน object เดียวกัน (Gson ปกติเก็บค่าสุดท้ายและทิ้งค่าแรกเงียบ ๆ) */
public final class StrictMigrationJsonParser {
    /** utility class ไม่ให้สร้าง instance */
    private StrictMigrationJsonParser() {}

    /**
     * แปลงข้อความเป็น JSON ต้องมีค่าเดียว ไม่มี key ซ้ำ ไม่เช่นนั้นโยน IllegalArgumentException("DUPLICATE_JSON_KEY")
     *
     * @param text ค่า text ชนิด String ที่เมธอดรับมา
     * @return ค่าชนิด JsonElement
     */
    public static JsonElement parse(String text) throws IOException {
        rejectDuplicateKeys(text);
        JsonReader reader = new JsonReader(new StringReader(text));
        reader.setStrictness(Strictness.STRICT);
        JsonElement value = JsonParser.parseReader(reader);
        if (reader.peek() != JsonToken.END_DOCUMENT) throw new IllegalArgumentException("EXPECTED_SINGLE_VALUE");
        return value;
    }

    /**
     * เดินผ่าน token ทั้งหมดและจำชื่อ key ของ object ที่เปิดอยู่ทุกชั้น
     *
     * @param text ค่า text ชนิด String ที่เมธอดรับมา
     */
    static void rejectDuplicateKeys(String text) throws IOException {
        JsonReader reader = new JsonReader(new StringReader(text));
        reader.setStrictness(Strictness.STRICT);
        ArrayDeque<Set<String>> stack = new ArrayDeque<Set<String>>();
        while (true) {
            JsonToken token = reader.peek();
            switch (token) {
                case BEGIN_OBJECT -> { reader.beginObject(); stack.push(new HashSet<>()); }
                case END_OBJECT -> { reader.endObject(); stack.pop(); }
                case BEGIN_ARRAY -> reader.beginArray();
                case END_ARRAY -> reader.endArray();
                case NAME -> { if (!stack.peek().add(reader.nextName())) throw new IllegalArgumentException("DUPLICATE_JSON_KEY"); }
                case END_DOCUMENT -> { return; }
                default -> reader.skipValue();
            }
        }
    }
}
