package com.docconvert.strategy;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;

import java.nio.file.Path;

/**
 * 파일 변환 전략을 정의하는 인터페이스.
 * <p>Strategy 패턴을 적용하여 소스-타겟 포맷 조합별로 변환 로직을 분리한다.</p>
 */
public interface ConversionStrategy {

    /**
     * 주어진 소스-타겟 변환을 지원하는지 확인한다.
     *
     * @param sourceFormat 소스 파일 포맷
     * @param targetFormat 타겟 파일 포맷
     * @return 지원 여부
     */
    boolean supports(FileFormat sourceFormat, FileFormat targetFormat);

    /**
     * 소스 파일을 타겟 포맷으로 변환한다.
     *
     * @param source  소스 파일 경로
     * @param target  타겟 파일 경로
     * @param options 변환 옵션
     * @throws ConversionException 변환 실패 시
     */
    void convert(Path source, Path target, ConversionOptions options) throws ConversionException;
}
