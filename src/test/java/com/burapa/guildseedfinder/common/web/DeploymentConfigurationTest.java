package com.burapa.guildseedfinder.common.web;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;
import org.springframework.core.env.PropertySource;

/** Resolve real profile files without creating Firebase clients or reading credentials. */
class DeploymentConfigurationTest {
    /**
     * ส่งผลจาก profile กลับให้ส่วนที่เรียกใช้
     *
     * @param name ชื่อที่จะนำไปใช้
     * @return ค่าชนิด MockEnvironment
     */
    private MockEnvironment profile(String name) throws Exception {
        MockEnvironment environment = new MockEnvironment();
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        for (PropertySource<?> source : loader.load("base", new ClassPathResource("application.yml"))) environment.getPropertySources().addLast(source);
        for (PropertySource<?> source : loader.load(name, new ClassPathResource("application-" + name + ".yml"))) environment.getPropertySources().addFirst(source);
        return environment;
    }

    /** ทดสอบกรณี liveRequiresExplicitCorsAndBindsThePublicInterface */
    @Test void liveRequiresExplicitCorsAndBindsThePublicInterface() throws Exception {
        MockEnvironment environment = profile("live");
        assertEquals("0.0.0.0", environment.getRequiredProperty("server.address"));
        assertEquals("10000", environment.getRequiredProperty("server.port"));
        assertEquals("false", environment.getRequiredProperty("app.firebase.emulator"));
        assertThrows(IllegalArgumentException.class, () -> environment.getRequiredProperty("app.cors.allowed-origins"));
        environment.setProperty("CORS_ALLOWED_ORIGINS", "https://example.web.app");
        assertEquals("https://example.web.app", environment.getRequiredProperty("app.cors.allowed-origins"));
    }

    /** ทดสอบกรณี liveUsesPlatformPortAheadOfTheFallbackServerPort */
    @Test void liveUsesPlatformPortAheadOfTheFallbackServerPort() throws Exception {
        MockEnvironment environment = profile("live");
        environment.setProperty("SERVER_PORT", "8084");
        assertEquals("8084", environment.getRequiredProperty("server.port"));
        environment.setProperty("PORT", "12345");
        assertEquals("12345", environment.getRequiredProperty("server.port"));
    }

    /** ทดสอบกรณี localKeepsLoopbackAndTheExistingEmulatorSettings */
    @Test void localKeepsLoopbackAndTheExistingEmulatorSettings() throws Exception {
        MockEnvironment environment = profile("local");
        assertEquals("127.0.0.1", environment.getRequiredProperty("server.address"));
        assertEquals("8082", environment.getRequiredProperty("server.port"));
        assertEquals("true", environment.getRequiredProperty("app.firebase.emulator"));
        assertEquals("burapa-ed6dd", environment.getRequiredProperty("app.firebase.project-id"));
        assertEquals("http://localhost:4201,http://127.0.0.1:4201", environment.getRequiredProperty("app.cors.allowed-origins"));
    }
}
