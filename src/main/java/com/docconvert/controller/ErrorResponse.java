package com.docconvert.controller;

import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * API 에러 응답을 정의하는 DTO.
 * <p>에러 코드, 메시지, 발생 시각을 포함한다.</p>
 */
@Builder
@Getter
public class ErrorResponse {

    /** 에러 코드 */
    private final String errorCode;

    /** 에러 메시지 */
    private final String message;

    /** 에러 발생 시각 */
    @Builder.Default
    private final LocalDateTime timestamp = LocalDateTime.now();
}
