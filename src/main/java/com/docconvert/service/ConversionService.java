package com.docconvert.service;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.ConversionResult;
import com.docconvert.model.FileFormat;
import com.docconvert.strategy.ConversionStrategy;
import com.docconvert.strategy.ConversionStrategyFactory;
import com.docconvert.util.FileValidator;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 파일 변환의 전체 흐름을 오케스트레이션하는 서비스.
 * <p>입력 검증 → 임시 저장 → 체크섬 계산 → 전략 선택 → 변환 수행 →
 * 결과 검증 → 무결성 재검증의 전체 파이프라인을 관리한다.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConversionService {

    private final FileValidator fileValidator;
    private final FileStorageService fileStorageService;
    private final ConversionStrategyFactory strategyFactory;
    private final ExecutorService conversionExecutor = Executors.newCachedThreadPool();

    /**
     * 업로드된 파일을 지정된 타겟 포맷으로 변환한다.
     *
     * @param file         업로드된 멀티파트 파일
     * @param targetFormat 변환 대상 포맷 확장자 (예: "pdf")
     * @return 변환 결과 (출력 파일 경로, 포맷, 크기, 소요 시간)
     * @throws ConversionException 검증 실패, 변환 실패, 타임아웃 등
     */
    public ConversionResult convert(MultipartFile file, String targetFormat) {
        long startTime = System.currentTimeMillis();

        // 1. 입력 파일 검증
        FileValidator.ValidatedFile validated = fileValidator.validate(file, targetFormat);

        Path sourceFile = null;
        Path targetFile = null;

        try {
            // 2. 임시 파일 저장
            sourceFile = fileStorageService.store(file, validated.sourceFormat().getExtension());

            // 3. 소스 무결성 체크섬 계산
            String sourceHash = sha256(sourceFile);

            // 4. Strategy 선택
            ConversionStrategy strategy = strategyFactory.getStrategy(
                    validated.sourceFormat(), validated.targetFormat());

            // 5. 타겟 임시 파일 생성
            targetFile = fileStorageService.createTargetFile(validated.targetFormat().getExtension());

            // 6. 변환 수행 (타임아웃 적용)
            ConversionOptions options = ConversionOptions.builder().build();
            long timeoutSeconds = getTimeoutSeconds(validated.sourceFormat());
            executeWithTimeout(strategy, sourceFile, targetFile, options, timeoutSeconds);

            // 7. 변환 후 검증
            validateOutput(targetFile);

            // 8. 소스 무결성 재검증
            String postHash = sha256(sourceFile);
            if (!sourceHash.equals(postHash)) {
                throw new ConversionException(ConversionException.CONVERSION_FAILED,
                        "Source file was modified during conversion");
            }

            long fileSizeBytes = Files.size(targetFile);
            long conversionTimeMs = System.currentTimeMillis() - startTime;

            log.info("Conversion completed: {} -> {} ({} bytes, {}ms)",
                    validated.sourceFormat(), validated.targetFormat(), fileSizeBytes, conversionTimeMs);

            // sourceFile 정리 (targetFile은 컨트롤러에서 응답 후 정리)
            Path sourceToCleanup = sourceFile;
            sourceFile = null; // finally에서 중복 정리 방지

            fileStorageService.cleanup(sourceToCleanup);

            return ConversionResult.builder()
                    .outputFile(targetFile)
                    .outputFormat(validated.targetFormat())
                    .fileSizeBytes(fileSizeBytes)
                    .conversionTimeMs(conversionTimeMs)
                    .build();

        } catch (ConversionException e) {
            cleanupTargetOnError(targetFile);
            throw e;
        } catch (IOException e) {
            cleanupTargetOnError(targetFile);
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "Conversion failed: " + e.getMessage(), e);
        } finally {
            if (sourceFile != null) {
                fileStorageService.cleanup(sourceFile);
            }
        }
    }

    /**
     * 타임아웃을 적용하여 변환을 실행한다.
     */
    private void executeWithTimeout(ConversionStrategy strategy, Path source, Path target,
                                    ConversionOptions options, long timeoutSeconds) {
        Callable<Void> task = () -> {
            strategy.convert(source, target, options);
            return null;
        };

        Future<Void> future = conversionExecutor.submit(task);
        try {
            future.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new ConversionException(ConversionException.TIMEOUT,
                    "Conversion timed out after " + timeoutSeconds + " seconds");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof ConversionException ce) {
                throw ce;
            }
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "Conversion failed: " + cause.getMessage(), cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "Conversion was interrupted", e);
        }
    }

    /**
     * 포맷 카테고리별 타임아웃(초)을 반환한다.
     */
    private long getTimeoutSeconds(FileFormat sourceFormat) {
        return switch (sourceFormat.getCategory()) {
            case DOCUMENT, EBOOK -> 300;  // 5분
            case SPREADSHEET -> 180;       // 3분
            case IMAGE -> 60;              // 1분
            case TEXT -> 30;               // 30초
        };
    }

    /**
     * 변환 출력 파일의 유효성을 검증한다.
     */
    private void validateOutput(Path output) throws IOException {
        if (!Files.exists(output)) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "Output file was not created");
        }
        if (Files.size(output) == 0) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "Output file is empty");
        }
    }

    /**
     * 파일의 SHA-256 체크섬을 스트리밍 방식으로 계산한다.
     * <p>파일 전체를 메모리에 로드하지 않으므로 대용량 파일에도 안전하다.</p>
     *
     * @param path 체크섬을 계산할 파일 경로
     * @return 16진수 SHA-256 해시 문자열
     * @throws IOException 파일 읽기 실패 시
     */
    private String sha256(Path path) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream is = Files.newInputStream(path);
                 DigestInputStream dis = new DigestInputStream(is, digest)) {
                byte[] buffer = new byte[8192];
                while (dis.read(buffer) != -1) {
                    // DigestInputStream이 자동으로 digest를 업데이트한다
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }

    /**
     * 애플리케이션 종료 시 변환 스레드 풀을 안전하게 종료한다.
     */
    @PreDestroy
    public void shutdown() {
        conversionExecutor.shutdown();
        try {
            if (!conversionExecutor.awaitTermination(30, TimeUnit.SECONDS)) {
                conversionExecutor.shutdownNow();
                log.warn("Conversion executor did not terminate gracefully, forced shutdown");
            }
        } catch (InterruptedException e) {
            conversionExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        log.info("Conversion executor shut down");
    }

    /**
     * 에러 발생 시 타겟 파일을 정리한다.
     */
    private void cleanupTargetOnError(Path targetFile) {
        if (targetFile != null) {
            fileStorageService.cleanup(targetFile);
        }
    }
}
