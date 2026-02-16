package com.docconvert.service;

import com.ibm.icu.text.CharsetDetector;
import com.ibm.icu.text.CharsetMatch;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * ICU4J를 사용하여 파일의 문자 인코딩을 감지하는 서비스.
 * <p>텍스트 파일(TXT, CSV, MD, HTML 등)의 인코딩을 자동으로 감지하여
 * CJK 인코딩 깨짐을 방지한다.</p>
 */
@Slf4j
@Service
public class EncodingDetectionService {

    private static final int DETECTION_BUFFER_SIZE = 8192;

    /**
     * 파일의 인코딩을 감지하여 반환한다.
     * <p>감지 실패 시 기본값으로 UTF-8을 반환한다.</p>
     *
     * @param file 인코딩을 감지할 파일 경로
     * @return 감지된 인코딩 (감지 실패 시 UTF-8)
     * @throws IOException 파일 읽기 실패 시
     */
    public Charset detect(Path file) throws IOException {
        try (InputStream is = Files.newInputStream(file)) {
            byte[] buffer = new byte[DETECTION_BUFFER_SIZE];
            int bytesRead = is.read(buffer);
            if (bytesRead <= 0) {
                log.warn("Empty file, defaulting to UTF-8: {}", file);
                return StandardCharsets.UTF_8;
            }

            byte[] data = (bytesRead < DETECTION_BUFFER_SIZE)
                    ? Arrays.copyOf(buffer, bytesRead)
                    : buffer;

            CharsetDetector detector = new CharsetDetector();
            detector.setText(data);
            CharsetMatch match = detector.detect();

            if (match != null && match.getConfidence() >= 50) {
                String charsetName = match.getName();
                log.debug("Detected encoding: {} (confidence: {}) for file: {}",
                        charsetName, match.getConfidence(), file);
                return Charset.forName(charsetName);
            }

            log.warn("Low confidence encoding detection for file: {}, defaulting to UTF-8", file);
            return StandardCharsets.UTF_8;
        }
    }
}
