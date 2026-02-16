package com.docconvert.strategy.text;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.service.EncodingDetectionService;
import com.docconvert.strategy.ConversionStrategy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Markdown 파일을 PDF로 변환하는 전략.
 * <p>MD → HTML (flexmark) → PDF (OpenHTMLToPDF) 파이프라인을 사용한다.
 * MarkdownToHtmlStrategy와 HtmlToPdfStrategy를 내부적으로 조합한다.</p>
 */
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

            // PDF에서 지원하지 않는 <input> 체크박스를 유니코드 문자로 대체
            htmlBody = replaceCheckboxInputs(htmlBody);

            // 완전한 HTML 문서로 래핑
            String fullHtml = wrapInHtmlDocument(htmlBody);

            // 2단계: HTML → PDF
            htmlToPdfStrategy.convertHtmlStringToPdf(fullHtml, target, source.toUri().toString());

        } catch (ConversionException e) {
            throw e;
        } catch (Exception e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "Markdown to PDF conversion failed: " + e.getMessage(), e);
        }
    }

    /**
     * HTML 내 체크박스 {@code <input>} 요소를 유니코드 문자로 대체한다.
     * <p>flexmark의 TaskListExtension이 생성하는 {@code <input type="checkbox">}는
     * PDF 렌더러에서 {@code <form>} 없이 사용되어 경고를 발생시킨다.
     * 체크된 항목은 ☑, 미체크 항목은 ☐ 문자로 대체한다.</p>
     *
     * @param html HTML 문자열
     * @return 체크박스가 유니코드로 대체된 HTML 문자열
     */
    private String replaceCheckboxInputs(String html) {
        html = html.replaceAll(
                "<input[^>]*checked[^>]*type=\"checkbox\"[^>]*/?>|<input[^>]*type=\"checkbox\"[^>]*checked[^>]*/?>",
                "\u2611 ");
        html = html.replaceAll(
                "<input[^>]*type=\"checkbox\"[^>]*/?>",
                "\u2610 ");
        return html;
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
                        pre { background-color: #f4f4f4; padding: 10px; overflow: hidden; }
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
