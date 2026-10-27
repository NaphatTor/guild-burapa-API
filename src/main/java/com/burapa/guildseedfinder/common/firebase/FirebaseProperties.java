package com.burapa.guildseedfinder.common.firebase;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.firebase")
public record FirebaseProperties(
        @NotBlank @Pattern(regexp = "burapa-ed6dd", message = "Only the configured Burapa project is supported") String projectId,
        boolean emulator) {
}
