package com.burapa.guildseedfinder.common.error;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
public class ApiErrorWriter {
    /**
     * เขียน response แบบ JSON error ด้วย status และรหัสที่กำหนด โดยใช้ข้อความคงที่เท่านั้น
     *
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     * @param status ค่า status ชนิด int ที่เมธอดรับมา
     * @param code ค่า code ชนิด ApiErrorCode ที่เมธอดรับมา
     */
    public void write(HttpServletResponse response, int status, ApiErrorCode code) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        // Both fields are fixed enum literals; never serialize tokens or authentication exceptions.
        response.getWriter().write("{\"error\":{\"code\":\"%s\",\"message\":\"%s\"}}".formatted(code.name(), code.message()));
    }
}
