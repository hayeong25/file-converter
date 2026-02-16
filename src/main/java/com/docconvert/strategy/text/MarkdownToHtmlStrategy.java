package com.docconvert.strategy.text;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.service.EncodingDetectionService;
import com.docconvert.strategy.ConversionStrategy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughExtension;
import com.vladsch.flexmark.ext.gfm.tasklist.TaskListExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.ast.Node;
import com.vladsch.flexmark.util.data.MutableDataSet;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Markdown 파일을 HTML로 변환하는 전략.
 * <p>flexmark-java를 사용하여 CommonMark + GFM 마크다운을 HTML로 변환한다.
 * 인코딩을 자동 감지하여 CJK 텍스트 깨짐을 방지한다.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MarkdownToHtmlStrategy implements ConversionStrategy {

    private final EncodingDetectionService encodingDetectionService;

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(FileFormat sourceFormat, FileFormat targetFormat) {
        return sourceFormat == FileFormat.MD && targetFormat == FileFormat.HTML;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void convert(Path source, Path target, ConversionOptions options) throws ConversionException {
        try {
            Charset encoding = (options.getSourceEncoding() != null)
                    ? options.getSourceEncoding()
                    : encodingDetectionService.detect(source);

            String markdown = Files.readString(source, encoding);

            String html = convertMarkdownToHtml(markdown);

            // 완전한 HTML 문서로 래핑
            String fullHtml = wrapInHtmlDocument(html);

            Files.writeString(target, fullHtml, StandardCharsets.UTF_8);
            log.info("Markdown converted to HTML: {} -> {}", source, target);
        } catch (ConversionException e) {
            throw e;
        } catch (IOException e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "Markdown to HTML conversion failed: " + e.getMessage(), e);
        }
    }

    /**
     * Markdown 텍스트를 HTML 본문으로 변환한다.
     *
     * @param markdown Markdown 텍스트
     * @return HTML 본문 문자열
     */
    public String convertMarkdownToHtml(String markdown) {
        MutableDataSet options = new MutableDataSet();
        options.set(Parser.EXTENSIONS, List.of(
                TablesExtension.create(),
                StrikethroughExtension.create(),
                TaskListExtension.create()
        ));
        Parser parser = Parser.builder(options).build();
        HtmlRenderer renderer = HtmlRenderer.builder(options).build();
        Node document = parser.parse(markdown);
        return renderer.render(document);
    }

    /**
     * HTML 본문을 완전한 HTML 문서로 래핑한다.
     */
    private String wrapInHtmlDocument(String bodyHtml) {
        return """
                <!DOCTYPE html>
                <html lang="ko">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <style>
                        body { font-family: 'Malgun Gothic', 'Noto Sans CJK KR', sans-serif; line-height: 1.6; padding: 20px; max-width: 800px; margin: 0 auto; }
                        a { color: #1a73e8; text-decoration: underline; }
                        pre { background-color: #f4f4f4; padding: 10px; border-radius: 4px; overflow-x: auto; }
                        code { background-color: #f4f4f4; padding: 2px 4px; border-radius: 2px; }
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
