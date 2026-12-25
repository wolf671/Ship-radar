package com.shipradar.system.api;

import com.shipradar.system.application.AdminProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Everything below /api/v1/admin needs {@code Authorization: Bearer <ADMIN_TOKEN>}. Without a token it is switched off. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AdminProperties.class)
class AdminTokenConfiguration implements WebMvcConfigurer, HandlerInterceptor {

    private final String token;

    AdminTokenConfiguration(AdminProperties properties) {
        this.token = properties.token();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/v1/admin/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Admin endpoints are off: ADMIN_TOKEN is not set");
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        // Takes the same time for every wrong token
        if (header == null || !MessageDigest.isEqual(bytes("Bearer " + token), bytes(header))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "The admin token is missing or wrong");
        }
        return true;
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
