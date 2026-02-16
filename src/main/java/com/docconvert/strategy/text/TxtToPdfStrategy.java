package com.docconvert.strategy.text;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.service.EncodingDetectionService;
import com.docconvert.strategy.ConversionStrategy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * TXT 파일을 PDF로 변환하는 전략.
 * <p>텍스트 내용의 인코딩을 자동 감지한 후 HTML로 래핑하고,
 * OpenHTMLToPDF를 사용하여 PDF로 렌더링한다.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TxtToPdfStrategy implements ConversionStrategy {

    private final EncodingDetectionService encodingDetectionService;
    private final HtmlToPdfStrategy htmlToPdfStrategy;

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(FileFormat sourceFormat, FileFormat targetFormat) {
        return sourceFormat == FileFormat.TXT && targetFormat == FileFormat.PDF;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void convert(Path source, Path target, ConversionOptions options) throws ConversionException {
        try {
            // 인코딩 감지
            Charset encoding = (options.getSourceEncoding() != null)
                    ? options.getSourceEncoding()
                    : encodingDetectionService.detect(source);

            String text = Files.readString(source, encoding);

            // HTML로 래핑 (텍스트를 <pre> 태그로 감싸서 원본 레이아웃 보존)
            String escapedText = escapeHtml(text);
            String html = wrapTextInHtml(escapedText);

            // HTML → PDF
            htmlToPdfStrategy.convertHtmlStringToPdf(html, target, source.toUri().toString());

            log.info("TXT converted to PDF: {} -> {}", source, target);
        } catch (ConversionException e) {
            throw e;
        } catch (Exception e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "TXT to PDF conversion failed: " + e.getMessage(), e);
        }
    }

    /**
     * HTML 특수 문자를 이스케이프한다.
     */
    private String escapeHtml(String text) {
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /**
     * 텍스트를 PDF 렌더링에 적합한 HTML 문서로 래핑한다.
     */
    private String wrapTextInHtml(String escapedText) {
        return """
                <!DOCTYPE html>
                <html lang="ko">
                <head>
                    <meta charset="UTF-8"/>
                    <style>
                        body { font-family: 'Malgun Gothic', 'Noto Sans CJK KR', 'Courier New', monospace; margin: 20px; }
                        pre { white-space: pre-wrap; word-wrap: break-word; font-size: 11pt; line-height: 1.5; }
                    </style>
                </head>
                <body>
                <pre>%s</pre>
                </body>
                </html>
                """.formatted(escapedText);
    }
}
