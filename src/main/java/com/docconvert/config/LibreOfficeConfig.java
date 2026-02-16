package com.docconvert.config;

import jakarta.annotation.PreDestroy;
import org.jodconverter.core.DocumentConverter;
import org.jodconverter.core.office.OfficeException;
import org.jodconverter.core.office.OfficeManager;
import org.jodconverter.local.LocalConverter;
import org.jodconverter.local.office.LocalOfficeManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * LibreOffice 및 jodconverter 설정을 관리하는 Configuration 클래스.
 * <p>메모리 절약을 위해 LibreOffice 프로세스를 지연 시작(lazy start)하며,
 * 일정 시간 미사용 시 자동 종료한다.
 * LibreOffice가 설치되어 있지 않아도 애플리케이션 기동에 실패하지 않는다.</p>
 */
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

    @Value("${jodconverter.local.idle-timeout-seconds:120}")
    private long idleTimeoutSeconds;

    private OfficeManager officeManager;
    private DocumentConverter converter;
    private final ReentrantLock lock = new ReentrantLock();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "libreoffice-idle-monitor");
        t.setDaemon(true);
        return t;
    });
    private ScheduledFuture<?> shutdownTask;

    /**
     * LazyDocumentConverter 빈을 생성하여 반환한다.
     * <p>실제 LibreOffice 프로세스는 최초 변환 요청 시에 시작되며,
     * 일정 시간 미사용 시 자동 종료되어 메모리를 절약한다.</p>
     *
     * @return LazyDocumentConverter 인스턴스 (비활성화 시 null)
     */
    @Bean
    public LazyDocumentConverter lazyDocumentConverter() {
        if (!enabled) {
            return null;
        }
        return new LazyDocumentConverter(this);
    }

    /**
     * LibreOffice 프로세스를 시작하고 DocumentConverter를 반환한다.
     * <p>이미 시작된 경우 기존 인스턴스를 반환하며, 유휴 타임아웃을 재설정한다.</p>
     *
     * @return DocumentConverter 인스턴스
     * @throws OfficeException LibreOffice 시작 실패 시
     */
    DocumentConverter acquireConverter() throws OfficeException {
        lock.lock();
        try {
            cancelShutdownTask();

            if (officeManager == null || !officeManager.isRunning()) {
                startOfficeManager();
            }

            scheduleShutdown();
            return converter;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 변환 작업 완료 후 유휴 타임아웃을 재설정한다.
     */
    void releaseConverter() {
        lock.lock();
        try {
            cancelShutdownTask();
            scheduleShutdown();
        } finally {
            lock.unlock();
        }
    }

    private void startOfficeManager() throws OfficeException {
        int[] ports = parsePorts(portNumbers);

        LocalOfficeManager.Builder builder = LocalOfficeManager.builder()
                .portNumbers(ports)
                .maxTasksPerProcess(maxTasksPerProcess);

        if (officeHome != null && !officeHome.isBlank()) {
            builder.officeHome(officeHome);
        }

        officeManager = builder.build();
        officeManager.start();

        converter = LocalConverter.builder()
                .officeManager(officeManager)
                .build();
    }

    private void scheduleShutdown() {
        shutdownTask = scheduler.schedule(this::stopOfficeManager, idleTimeoutSeconds, TimeUnit.SECONDS);
    }

    private void cancelShutdownTask() {
        if (shutdownTask != null && !shutdownTask.isDone()) {
            shutdownTask.cancel(false);
        }
    }

    private void stopOfficeManager() {
        lock.lock();
        try {
            if (officeManager != null && officeManager.isRunning()) {
                try {
                    officeManager.stop();
                } catch (OfficeException ignored) {
                }
                officeManager = null;
                converter = null;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 애플리케이션 종료 시 LibreOffice 프로세스와 스케줄러를 종료한다.
     */
    @PreDestroy
    public void destroy() {
        scheduler.shutdownNow();
        stopOfficeManager();
    }

    private int[] parsePorts(String portNumbers) {
        String[] parts = portNumbers.split(",");
        int[] ports = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            ports[i] = Integer.parseInt(parts[i].trim());
        }
        return ports;
    }
}
