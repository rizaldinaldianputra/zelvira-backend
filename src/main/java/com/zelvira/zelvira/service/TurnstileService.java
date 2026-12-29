package com.zelvira.zelvira.service;

import java.util.Map;
import java.util.Arrays;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

@Service
public class TurnstileService {
    private static final String VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";

    @Value("${app.turnstile.secret-key:}")
    private String secretKey;

    @Value("${app.turnstile.hostnames:}")
    private String allowedHostnames;

    public void verify(String token) {
        if (secretKey == null || secretKey.isBlank()) {
            throw new IllegalStateException("CAPTCHA belum dikonfigurasi.");
        }
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Selesaikan verifikasi CAPTCHA terlebih dahulu.");
        }
        if (token.length() > 2048) {
            throw new IllegalArgumentException("Token CAPTCHA tidak valid.");
        }
        if (allowedHostnames == null || allowedHostnames.isBlank()) {
            throw new IllegalStateException("Hostname CAPTCHA belum dikonfigurasi.");
        }

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(5000);
        RestTemplate client = new RestTemplate(factory);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("secret", secretKey);
        body.add("response", token);

        try {
            Map<?, ?> result = client.postForObject(VERIFY_URL, new HttpEntity<>(body, headers), Map.class);
            if (result == null || !Boolean.TRUE.equals(result.get("success"))
                    || !"signup".equals(result.get("action"))
                    || Arrays.stream(allowedHostnames.split(","))
                            .map(String::trim)
                            .noneMatch(host -> host.equals(result.get("hostname")))) {
                throw new IllegalArgumentException("Verifikasi CAPTCHA gagal atau kedaluwarsa. Coba lagi.");
            }
        } catch (RestClientException error) {
            throw new IllegalArgumentException("Verifikasi CAPTCHA tidak tersedia. Coba lagi.", error);
        }
    }
}
