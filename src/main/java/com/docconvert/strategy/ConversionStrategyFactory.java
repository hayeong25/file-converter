package com.docconvert.strategy;

import com.docconvert.model.ConversionException;
import com.docconvert.model.FileFormat;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 소스-타겟 포맷 조합에 맞는 변환 전략을 선택하는 팩토리 컴포넌트.
 * <p>등록된 모든 {@link ConversionStrategy} 빈 중에서 지원하는 전략을 찾아 반환한다.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversionStrategyFactory {

    private final List<ConversionStrategy> strategies;

    /**
     * 소스-타겟 포맷 조합을 지원하는 변환 전략을 반환한다.
     *
     * @param sourceFormat 소스 파일 포맷
     * @param targetFormat 타겟 파일 포맷
     * @return 지원하는 변환 전략
     * @throws ConversionException 지원하는 전략이 없는 경우 (UNSUPPORTED_FORMAT)
     */
    public ConversionStrategy getStrategy(FileFormat sourceFormat, FileFormat targetFormat) {
        return strategies.stream()
                .filter(strategy -> strategy.supports(sourceFormat, targetFormat))
                .findFirst()
                .orElseThrow(() -> new ConversionException(
                        ConversionException.UNSUPPORTED_FORMAT,
                        String.format("No conversion strategy found for %s -> %s",
                                sourceFormat, targetFormat)
                ));
    }
}
