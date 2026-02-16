package com.docconvert.model;

import lombok.Builder;
import lombok.Getter;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 파일 변환 시 적용할 옵션을 정의하는 클래스.
 * <p>인코딩, 이미지 품질, DPI, 폰트 임베딩, 타임아웃 등의 설정을 포함한다.</p>
 */
@Builder
@Getter
public class ConversionOptions {

    /** 소스 파일 인코딩. null이면 자동 감지 */
    @Builder.Default
    private final Charset sourceEncoding = null;

    /** 타겟 파일 인코딩 */
    @Builder.Default
    private final Charset targetEncoding = StandardCharsets.UTF_8;

    /** 이미지 품질 (0.0~1.0, 손실 포맷용) */
    @Builder.Default
    private final float imageQuality = 0.92f;

    /** 래스터 출력 해상도 (DPI) */
    @Builder.Default
    private final int dpi = 300;

    /** PDF 출력 시 폰트 임베딩 여부 */
    @Builder.Default
    private final boolean embedFonts = true;

    /** 추가 폰트 디렉토리 경로 목록 */
    @Builder.Default
    private final List<String> fontPaths = List.of();

    /** 변환 타임아웃 (초) */
    @Builder.Default
    private final long timeoutSeconds = 300;

    /** 최대 파일 크기 (바이트) */
    @Builder.Default
    private final long maxFileSizeBytes = 200 * 1024 * 1024;
}
