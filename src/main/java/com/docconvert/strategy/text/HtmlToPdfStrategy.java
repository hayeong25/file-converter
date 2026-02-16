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

    /** CSS에서 사용하는 폰트 패밀리 이름 목록 */
    private static final String[] CSS_FONT_FAMILIES = {
            "Malgun Gothic", "Noto Sans CJK KR", "sans-serif"
    };

    /**
     * 시스템에 설치된 CJK 폰트를 PDF 렌더러에 등록한다.
     * <p>CSS font-family에서 사용하는 모든 이름에 대해 폰트를 등록하여
     * OpenHTMLToPDF가 CJK 글리프를 정상적으로 렌더링할 수 있도록 한다.</p>
     */
    private void registerSystemFonts(PdfRendererBuilder builder) {
        String[][] fontConfigs = {
                {"C:/Windows/Fonts/malgun.ttf", "400"},       // 맑은 고딕 Regular
                {"C:/Windows/Fonts/malgunbd.ttf", "700"},     // 맑은 고딕 Bold
                {"/usr/share/fonts/truetype/noto/NotoSansCJK-Regular.ttc", "400"},
                {"/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc", "400"}
        };

        boolean fontRegistered = false;

        for (String[] config : fontConfigs) {
            Path path = Path.of(config[0]);
            int weight = Integer.parseInt(config[1]);
            if (!Files.exists(path)) {
                continue;
            }
            try {
                for (String family : CSS_FONT_FAMILIES) {
                    builder.useFont(path.toFile(), family, weight, PdfRendererBuilder.FontStyle.NORMAL, true);
                }
                log.debug("Registered CJK font: {} (weight: {})", config[0], weight);
                fontRegistered = true;
            } catch (Exception e) {
                log.warn("Failed to register font: {}", config[0], e);
            }
        }

        if (!fontRegistered) {
            log.warn("No CJK font found. CJK text may not render correctly in PDF.");
        }
    }
}
