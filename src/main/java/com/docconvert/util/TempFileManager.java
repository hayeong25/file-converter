package com.docconvert.util;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

/**
 * 임시 파일 생성 및 정리를 관리하는 컴포넌트.
 * <p>변환 과정에서 생성되는 임시 파일의 라이프사이클을 관리한다.</p>
 */
@Slf4j
@Component
public class TempFileManager {

    private final Path tempDir;
    private final boolean cleanupOnStartup;

    public TempFileManager(
            @Value("${docconvert.temp-dir}") String tempDirPath,
            @Value("${docconvert.cleanup-on-startup:true}") boolean cleanupOnStartup) {
        this.tempDir = Paths.get(tempDirPath);
        this.cleanupOnStartup = cleanupOnStartup;
    }

    /**
     * 애플리케이션 시작 시 임시 디렉토리를 생성하고, 설정에 따라 기존 파일을 정리한다.
     *
     * @throws IOException 디렉토리 생성 실패 시
     */
    @PostConstruct
    public void init() throws IOException {
        Files.createDirectories(tempDir);
        log.info("Temp directory initialized: {}", tempDir);

        if (cleanupOnStartup) {
            cleanupAll();
            log.info("Startup cleanup completed");
        }
    }

    /**
     * 지정된 접두사와 확장자로 임시 파일을 생성한다.
     *
     * @param prefix    파일명 접두사
     * @param extension 파일 확장자 (예: "pdf")
     * @return 생성된 임시 파일의 경로
     * @throws IOException 파일 생성 실패 시
     */
    public Path createTempFile(String prefix, String extension) throws IOException {
        Files.createDirectories(tempDir);
        return Files.createTempFile(tempDir, prefix + "_", "." + extension);
    }

    /**
     * 단일 파일을 삭제한다.
     *
     * @param file 삭제할 파일 경로
     */
    public void cleanup(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
            log.debug("Cleaned up temp file: {}", file);
        } catch (IOException e) {
            log.warn("Failed to cleanup temp file: {}", file, e);
        }
    }

    /**
     * 임시 디렉토리 내의 모든 파일을 정리한다.
     */
    public void cleanupAll() {
        if (!Files.exists(tempDir)) {
            return;
        }
        try (Stream<Path> files = Files.list(tempDir)) {
            files.forEach(this::cleanup);
            log.info("All temp files cleaned up from: {}", tempDir);
        } catch (IOException e) {
            log.warn("Failed to cleanup temp directory: {}", tempDir, e);
        }
    }

    /**
     * 임시 디렉토리 경로를 반환한다.
     *
     * @return 임시 디렉토리 경로
     */
    public Path getTempDir() {
        return tempDir;
    }
}
