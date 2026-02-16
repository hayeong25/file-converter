package com.docconvert.config;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.jodconverter.core.DocumentConverter;
import org.jodconverter.core.office.OfficeException;
import org.jodconverter.core.office.OfficeManager;
import org.jodconverter.local.LocalConverter;
import org.jodconverter.local.office.LocalOfficeManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * LibreOffice 및 jodconverter 설정을 관리하는 Configuration 클래스.
 * <p>OfficeManager의 라이프사이클(시작/종료)을 관리하고,
 * DocumentConverter 빈을 등록한다.
 * LibreOffice가 설치되어 있지 않아도 애플리케이션 기동에 실패하지 않는다.</p>
 */
@Slf4j
@Configuration
public class LibreOfficeConfig {

    @Value("${jodconverter.local.office-home:#{null}}")
    private String officeHome;

    @Value("${jodconverter.local.port-numbers:2002}")
    private String portNumbers;

    @Value("${jodconverter.local.max-tasks-per-process:200}")
    private int maxTasksPerProcess;

    @Value("${jodconverter.local.enabled:true}")
    private boolean enabled;

    private OfficeManager officeManager;

    /**
     * DocumentConverter 빈을 생성하여 반환한다.
     * <p>LibreOffice가 설치되어 있지 않은 경우 null을 반환하며,
     * 런타임에 LibreOffice 변환 요청 시에만 예외가 발생한다.</p>
     *
     * @return DocumentConverter 인스턴스 (LibreOffice 미설치 시 null)
     */
    @Bean
    public DocumentConverter documentConverter() {
        if (!enabled) {
            log.info("LibreOffice integration is disabled");
            return null;
        }

        try {
            int[] ports = parsePorts(portNumbers);

            LocalOfficeManager.Builder builder = LocalOfficeManager.builder()
                    .portNumbers(ports)
                    .maxTasksPerProcess(maxTasksPerProcess);

            if (officeHome != null && !officeHome.isBlank()) {
                builder.officeHome(officeHome);
            }

            officeManager = builder.build();
            officeManager.start();
            log.info("LibreOffice OfficeManager started successfully");

            return LocalConverter.builder()
                    .officeManager(officeManager)
                    .build();
        } catch (Exception e) {
            log.warn("LibreOffice is not available. Document conversion using LibreOffice will be disabled: {}",
                    e.getMessage());
            officeManager = null;
            return null;
        }
    }

    /**
     * 애플리케이션 종료 시 OfficeManager를 종료한다.
     */
    @PreDestroy
    public void stop() {
        if (officeManager != null) {
            try {
                officeManager.stop();
                log.info("LibreOffice OfficeManager stopped");
            } catch (OfficeException e) {
                log.warn("Failed to stop LibreOffice OfficeManager: {}", e.getMessage());
            }
        }
    }

    /**
     * 쉼표로 구분된 포트 문자열을 정수 배열로 파싱한다.
     */
    private int[] parsePorts(String portNumbers) {
        String[] parts = portNumbers.split(",");
        int[] ports = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            ports[i] = Integer.parseInt(parts[i].trim());
        }
        return ports;
    }
}
