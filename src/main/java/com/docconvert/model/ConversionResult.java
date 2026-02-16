package com.docconvert.model;

import lombok.Builder;
import lombok.Getter;

import java.nio.file.Path;

/**
 * 파일 변환 결과를 담는 클래스.
 * <p>변환된 파일 경로, 출력 포맷, 파일 크기, 변환 소요 시간을 포함한다.</p>
 */
@Builder
@Getter
public class ConversionResult {

    /** 변환된 출력 파일 경로 */
    private final Path outputFile;

    /** 출력 파일 포맷 */
    private final FileFormat outputFormat;

    /** 출력 파일 크기 (바이트) */
    private final long fileSizeBytes;

    /** 변환 소요 시간 (밀리초) */
    private final long conversionTimeMs;
}
