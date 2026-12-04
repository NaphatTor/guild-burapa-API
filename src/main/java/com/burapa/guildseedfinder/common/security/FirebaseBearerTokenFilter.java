package com.burapa.guildseedfinder.common.security;

import com.burapa.guildseedfinder.auth.service.UserProfileResolver;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.ApiErrorCode;
import com.burapa.guildseedfinder.common.error.ApiErrorWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import com.burapa.guildseedfinder.auth.Model.UserProfile;
import java.util.ArrayList;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.context.SecurityContext;

@Component
public class FirebaseBearerTokenFilter extends OncePerRequestFilter {
    private final IdTokenVerifier verifier;
    private final UserProfileResolver profiles;
    private final ApiErrorWriter errors;

    /**
     * รับ verifier, ตัวหาโปรไฟล์ และตัวเขียน error
     *
     * @param verifier ตัวช่วย IdTokenVerifier ที่เมธอดนี้เรียกใช้
     * @param profiles ค่า profiles ชนิด UserProfileResolver ที่เมธอดรับมา
     * @param errors ค่า errors ชนิด ApiErrorWriter ที่เมธอดรับมา
     */
    public FirebaseBearerTokenFilter(IdTokenVerifier verifier, UserProfileResolver profiles, ApiErrorWriter errors) {
        this.verifier = verifier;
        this.profiles = profiles;
        this.errors = errors;
    }

    /**
     * อ่าน Bearer token ตรวจ แล้วตั้งผู้ใช้ใน SecurityContext ถ้าผิดตอบ 401, 403 หรือ 503
     *
     * @param request คำขอ HTTP ที่เข้ามา อ่านส่วนหัวและเส้นทางได้จากค่านี้
     * @param response ผลตอบกลับ HTTP ที่เมธอดสามารถตั้งสถานะหรือเขียนข้อมูลลงไปได้
     * @param chain ตัวกรองลำดับถัดไป เรียกต่อเมื่อคำขอผ่านเงื่อนไข
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ArrayList<String> headers = Collections.list(request.getHeaders(HttpHeaders.AUTHORIZATION));
        if (headers.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        String header = headers.getFirst();
        if (headers.size() != 1 || !header.regionMatches(true, 0, "Bearer ", 0, 7)
                || header.length() <= 7 || header.substring(7).chars().anyMatch(Character::isWhitespace)) {
            errors.write(response, 401, ApiErrorCode.AUTHENTICATION_REQUIRED);
            return;
        }
        try {
            String uid = verifier.verifyUid(header.substring(7));
            if (uid == null || uid.isBlank()) throw new BadCredentialsException("Missing UID");
            // Only onboarding may be reached before an active application profile exists.
            // This identity has no application roles and cannot authorize inventory or admin requests.
            boolean onboarding = request.getRequestURI().equals(request.getContextPath() + "/api/v1/auth/registration")
                    && (request.getMethod().equals("GET") || request.getMethod().equals("POST"));
            UserProfile profile = onboarding ? null : profiles.requireActive(uid);
            UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken.authenticated(onboarding ? uid : profile, null,
                    onboarding ? List.of() : List.of(new SimpleGrantedAuthority("ROLE_" + profile.role().name())));
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
        } catch (AuthenticationException exception) {
            SecurityContextHolder.clearContext();
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            errors.write(response, 401, ApiErrorCode.AUTHENTICATION_REQUIRED);
            return;
        } catch (AccessDeniedException exception) {
            SecurityContextHolder.clearContext();
            errors.write(response, 403, ApiErrorCode.ACCESS_DENIED);
            return;
        } catch (DataUnavailableException exception) {
            SecurityContextHolder.clearContext();
            errors.write(response, 503, ApiErrorCode.DATA_UNAVAILABLE);
            return;
        }
        chain.doFilter(request, response);
    }
}
