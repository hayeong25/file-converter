package com.docconvert.strategy.text;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.service.EncodingDetectionService;
import com.docconvert.strategy.ConversionStrategy;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.helper.W3CDom;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * HTML 파일을 PDF로 변환하는 전략.
 * <p>OpenHTMLToPDF를 사용하여 HTML/CSS를 PDF로 렌더링한다.
 * CJK 폰트 임베딩을 처리하여 한국어 텍스트가 정상 출력되도록 한다.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HtmlToPdfStrategy implements ConversionStrategy {

    private final EncodingDetectionService encodingDetectionService;

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(FileFormat sourceFormat, FileFormat targetFormat) {
        return sourceFormat == FileFormat.HTML && targetFormat == FileFormat.PDF;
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

            String html = Files.readString(source, encoding);
            convertHtmlStringToPdf(html, target, source.toUri().toString());

            log.info("HTML converted to PDF: {} -> {}", source, target);
        } catch (ConversionException e) {
            throw e;
        } catch (Exception e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "HTML to PDF conversion failed: " + e.getMessage(), e);
        }
    }

    /**
     * HTML 문자열을 PDF 파일로 변환한다.
     *
     * @param html    HTML 문자열
     * @param target  출력 PDF 파일 경로
     * @param baseUri 기본 URI (리소스 참조용)
     * @throws Exception 변환 실패 시
     */
    public void convertHtmlStringToPdf(String html, Path target, String baseUri) throws Exception {
        // Jsoup으로 HTML을 파싱하여 W3C DOM으로 변환
        Document jsoupDoc = Jsoup.parse(html);
        jsoupDoc.outputSettings().syntax(Document.OutputSettings.Syntax.xml);

        W3CDom w3cDom = new W3CDom();
        org.w3c.dom.Document w3cDoc = w3cDom.fromJsoup(jsoupDoc);

        try (OutputStream os = Files.newOutputStream(target)) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.withW3cDocument(w3cDoc, baseUri);

            // 시스템 폰트에서 CJK 폰트 탐색 및 등록
            registerSystemFonts(builder);

            builder.toStream(os);
            builder.run();
        }
    }

    /**
     * 시스템에 설치된 CJK 폰트를 PDF 렌더러에 등록한다.
     */
    private void registerSystemFonts(PdfRendererBuilder builder) {
        // Windows 폰트 경로
        String[] fontPaths = {
                "C:/Windows/Fonts/malgun.ttf",      // 맑은 고딕
                "C:/Windows/Fonts/malgunbd.ttf",     // 맑은 고딕 Bold
                "/usr/share/fonts/truetype/noto/NotoSansCJK-Regular.ttc", // Linux Noto CJK
                "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
        };

        for (String fontPath : fontPaths) {
            Path path = Path.of(fontPath);
            if (Files.exists(path)) {
                try {
                    builder.useFont(path.toFile(), "sans-serif");
                    log.debug("Registered CJK font: {}", fontPath);
                    return;
                } catch (Exception e) {
                    log.warn("Failed to register font: {}", fontPath, e);
                }
            }
        }
        log.warn("No CJK font found. CJK text may not render correctly in PDF.");
    }
}
