package com.docconvert.scheduler;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Render 무료 티어 슬립 방지를 위해 배포된 서비스에 주기적으로 접속하는 스케줄러.
 */
@Component
public class HealthCheckScheduler {

    private static final Logger log = LoggerFactory.getLogger(HealthCheckScheduler.class);
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final HttpClient httpClient;
    private final String healthCheckUrl;

    /**
     * HealthCheckScheduler 생성자.
     *
     * @param healthCheckUrl 헬스 체크 대상 URL
     */
    public HealthCheckScheduler(
            @Value("${docconvert.health-check-url:http://file-converter-43eh.onrender.com}") String healthCheckUrl) {
        this.healthCheckUrl = healthCheckUrl;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    /**
     * 1시간마다 배포된 서비스에 HTTP GET 요청을 보내 슬립을 방지한다.
     */
    @SuppressWarnings("HttpUrlsUsage")
    @Scheduled(fixedRate = 3600000)
    public void pingService() {
        String timestamp = LocalDateTime.now().format(FORMATTER);
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(healthCheckUrl))
                    .timeout(Duration.ofSeconds(30))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            log.info("[{}] Health check OK - status: {}", timestamp, response.statusCode());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("[{}] Health check interrupted", timestamp);
        } catch (Exception e) {
            log.warn("[{}] Health check failed: {}", timestamp, e.getMessage());
        }
    }
}
