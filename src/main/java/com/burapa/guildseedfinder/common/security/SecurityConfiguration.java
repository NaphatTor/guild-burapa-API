package com.burapa.guildseedfinder.common.security;

import com.burapa.guildseedfinder.common.error.ApiErrorCode;
import com.burapa.guildseedfinder.common.error.ApiErrorWriter;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {
    /**
     * AuthenticationManager ที่ปฏิเสธทุกคำขอ เพื่อไม่ให้ Boot สร้างบัญชีเริ่มต้น
     *
     * @return ค่าชนิด AuthenticationManager
     */
    @Bean
    AuthenticationManager authenticationManager() {
        // Prevent Boot from creating an unused default username/password account.
        return authentication -> { throw new BadCredentialsException("Only Firebase Bearer authentication is supported."); };
    }

    /**
     * กำหนด security: stateless, สิทธิ์ตามเส้นทาง, ข้อความ 401/403 และใส่ filter ตรวจ Bearer token
     *
     * @param http ตัวช่วย HttpSecurity ที่เมธอดนี้เรียกใช้
     * @param filter ค่า filter ชนิด FirebaseBearerTokenFilter ที่เมธอดรับมา
     * @param errors ค่า errors ชนิด ApiErrorWriter ที่เมธอดรับมา
     * @return ชุดตัวกรองและกฎความปลอดภัยของ Spring
     */
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, FirebaseBearerTokenFilter filter, ApiErrorWriter errors) throws Exception {
        return http.cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // The container re-dispatches unhandled failures to /error. That internal ERROR dispatch must not be
                        // re-authorized as an anonymous request, or every failure turns into 401/403. A direct client
                        // request to /error is a REQUEST dispatch and still reaches denyAll below.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/health", "/api/v1/health/ready").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/registration").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/registration").authenticated()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/**").hasAnyRole("MEMBER", "ADMIN")
                        .anyRequest().denyAll())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) -> {
                            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
                            errors.write(response, 401, ApiErrorCode.AUTHENTICATION_REQUIRED);
                        })
                        .accessDeniedHandler((request, response, exception) -> errors.write(response, 403, ApiErrorCode.ACCESS_DENIED)))
                .addFilterBefore(filter, UsernamePasswordAuthenticationFilter.class).build();
    }

    /**
     * ปิดการลงทะเบียน filter ซ้ำใน servlet เพื่อให้รันครั้งเดียวใน SecurityFilterChain
     *
     * @param filter ค่า filter ชนิด FirebaseBearerTokenFilter ที่เมธอดรับมา
     * @return ค่าชนิด {@code FilterRegistrationBean<FirebaseBearerTokenFilter>}
     */
    @Bean
    FilterRegistrationBean<FirebaseBearerTokenFilter> disableServletFilterRegistration(FirebaseBearerTokenFilter filter) {
        FilterRegistrationBean<FirebaseBearerTokenFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false); // Run exactly once, inside the SecurityFilterChain.
        return registration;
    }

    /**
     * ตั้งค่า CORS ตาม origin ที่กำหนดชัดเจน ห้ามใช้ wildcard
     *
     * @param origins ค่า origins ชนิด String ที่เมธอดรับมา
     * @return ค่าชนิด UrlBasedCorsConfigurationSource
     */
    @Bean
    UrlBasedCorsConfigurationSource corsConfigurationSource(@Value("${app.cors.allowed-origins}") String origins) {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> allowed = Arrays.stream(origins.split(",")).map(String::trim).filter(value -> !value.isBlank()).toList();
        if (allowed.isEmpty() || allowed.stream().anyMatch(value -> value.contains("*"))) {
            throw new IllegalStateException("CORS requires explicit allowed origins.");
        }
        configuration.setAllowedOrigins(allowed);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE));
        configuration.setAllowCredentials(false);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }
}
