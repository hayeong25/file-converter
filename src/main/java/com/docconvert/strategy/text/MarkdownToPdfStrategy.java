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
 * Markdown 파일을 PDF로 변환하는 전략.
 * <p>MD → HTML (flexmark) → PDF (OpenHTMLToPDF) 파이프라인을 사용한다.
 * MarkdownToHtmlStrategy와 HtmlToPdfStrategy를 내부적으로 조합한다.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MarkdownToPdfStrategy implements ConversionStrategy {

    private final MarkdownToHtmlStrategy markdownToHtmlStrategy;
    private final HtmlToPdfStrategy htmlToPdfStrategy;
    private final EncodingDetectionService encodingDetectionService;

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(FileFormat sourceFormat, FileFormat targetFormat) {
        return sourceFormat == FileFormat.MD && targetFormat == FileFormat.PDF;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void convert(Path source, Path target, ConversionOptions options) throws ConversionException {
        try {
            // 1단계: Markdown → HTML (메모리 내 처리)
            Charset encoding = (options.getSourceEncoding() != null)
                    ? options.getSourceEncoding()
                    : encodingDetectionService.detect(source);

            String markdown = Files.readString(source, encoding);
            String htmlBody = markdownToHtmlStrategy.convertMarkdownToHtml(markdown);

            // 완전한 HTML 문서로 래핑
            String fullHtml = wrapInHtmlDocument(htmlBody);

            // 2단계: HTML → PDF
            htmlToPdfStrategy.convertHtmlStringToPdf(fullHtml, target, source.toUri().toString());

            log.info("Markdown converted to PDF: {} -> {}", source, target);
        } catch (ConversionException e) {
            throw e;
        } catch (Exception e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "Markdown to PDF conversion failed: " + e.getMessage(), e);
        }
    }

    /**
     * HTML 본문을 PDF 렌더링에 적합한 완전한 HTML 문서로 래핑한다.
     */
    private String wrapInHtmlDocument(String bodyHtml) {
        return """
                <!DOCTYPE html>
                <html lang="ko">
                <head>
                    <meta charset="UTF-8"/>
                    <style>
                        body { font-family: 'Malgun Gothic', 'Noto Sans CJK KR', sans-serif; line-height: 1.6; padding: 20px; }
                        a { color: #1a73e8; text-decoration: underline; }
                        pre { background-color: #f4f4f4; padding: 10px; overflow-x: auto; }
                        code { background-color: #f4f4f4; padding: 2px 4px; }
                        table { border-collapse: collapse; width: 100%%; }
                        th, td { border: 1px solid #ddd; padding: 8px; text-align: left; }
                        th { background-color: #f2f2f2; }
                        img { max-width: 100%%; }
                    </style>
                </head>
                <body>
                %s
                </body>
                </html>
                """.formatted(bodyHtml);
    }
}
