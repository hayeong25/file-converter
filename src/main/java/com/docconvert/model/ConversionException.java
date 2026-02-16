package com.docconvert.model;

import lombok.Getter;

/**
 * 파일 변환 과정에서 발생하는 비즈니스 예외 클래스.
 * <p>에러 코드와 상세 메시지를 포함하여 클라이언트에게 구체적인 오류 정보를 전달한다.</p>
 */
@Getter
public class ConversionException extends RuntimeException {

    /** 지원하지 않는 파일 포맷 */
    public static final String UNSUPPORTED_FORMAT = "UNSUPPORTED_FORMAT";

    /** 파일 크기 초과 */
    public static final String FILE_TOO_LARGE = "FILE_TOO_LARGE";

    /** 변환 실패 */
    public static final String CONVERSION_FAILED = "CONVERSION_FAILED";

    /** 검증 실패 */
    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";

    /** 변환 타임아웃 */
    public static final String TIMEOUT = "TIMEOUT";

    /** 에러 코드 */
    private final String errorCode;

    /** 상세 설명 */
    private final String detail;

    /**
     * ConversionException을 생성한다.
     *
     * @param errorCode 에러 코드 (예: UNSUPPORTED_FORMAT)
     * @param detail    상세 설명 메시지
     */
    public ConversionException(String errorCode, String detail) {
        super(detail);
        this.errorCode = errorCode;
        this.detail = detail;
    }

    /**
     * 원인 예외를 포함하는 ConversionException을 생성한다.
     *
     * @param errorCode 에러 코드
     * @param detail    상세 설명 메시지
     * @param cause     원인 예외
     */
    public ConversionException(String errorCode, String detail, Throwable cause) {
        super(detail, cause);
        this.errorCode = errorCode;
        this.detail = detail;
    }
}
