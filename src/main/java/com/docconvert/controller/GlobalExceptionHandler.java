package com.docconvert.controller;

import com.docconvert.model.ConversionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * 전역 예외 처리를 담당하는 RestControllerAdvice.
 * <p>ConversionException, MaxUploadSizeExceededException 및 기타 예외를
 * 적절한 HTTP 상태 코드와 ErrorResponse로 변환한다.</p>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * ConversionException을 처리하여 적절한 HTTP 상태 코드로 응답한다.
     *
     * @param e 발생한 ConversionException
     * @return 에러 코드에 따른 HTTP 응답
     */
    @ExceptionHandler(ConversionException.class)
    public ResponseEntity<ErrorResponse> handleConversionException(ConversionException e) {
        log.warn("Conversion error [{}]: {}", e.getErrorCode(), e.getDetail());

        HttpStatus status = mapToHttpStatus(e.getErrorCode());
        ErrorResponse response = ErrorResponse.builder()
                .errorCode(e.getErrorCode())
                .message(e.getDetail())
                .build();

        return ResponseEntity.status(status).body(response);
    }

    /**
     * 파일 업로드 크기 초과 예외를 처리한다.
     *
     * @param e 발생한 MaxUploadSizeExceededException
     * @return 413 Payload Too Large 응답
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException e) {
        log.warn("Upload size exceeded: {}", e.getMessage());

        ErrorResponse response = ErrorResponse.builder()
                .errorCode(ConversionException.FILE_TOO_LARGE)
                .message("File upload size exceeds the maximum allowed limit")
                .build();

        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).body(response);
    }

    /**
     * 기타 예외를 처리한다.
     *
     * @param e 발생한 예외
     * @return 500 Internal Server Error 응답
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception e) {
        log.error("Unexpected error: {}", e.getMessage(), e);

        ErrorResponse response = ErrorResponse.builder()
                .errorCode("INTERNAL_ERROR")
                .message("An unexpected error occurred")
                .build();

        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }

    /**
     * ConversionException 에러 코드를 HTTP 상태 코드로 매핑한다.
     */
    private HttpStatus mapToHttpStatus(String errorCode) {
        return switch (errorCode) {
            case ConversionException.UNSUPPORTED_FORMAT -> HttpStatus.BAD_REQUEST;
            case ConversionException.FILE_TOO_LARGE -> HttpStatus.CONTENT_TOO_LARGE;
            case ConversionException.VALIDATION_FAILED -> HttpStatus.UNPROCESSABLE_CONTENT;
            case ConversionException.TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
            case ConversionException.CONVERSION_FAILED -> HttpStatus.INTERNAL_SERVER_ERROR;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    }
}
