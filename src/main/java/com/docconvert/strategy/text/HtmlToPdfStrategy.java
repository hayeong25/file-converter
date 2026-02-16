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
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * HTML 파일을 PDF로 변환하는 전략.
 * <p>OpenHTMLToPDF를 사용하여 HTML/CSS를 PDF로 렌더링한다.
 * CJK 폰트 임베딩과 Latin Extended 폴백 폰트를 처리하여
 * 한국어 텍스트와 특수 라틴 문자(ō 등)가 정상 출력되도록 한다.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HtmlToPdfStrategy implements ConversionStrategy {

    private final EncodingDetectionService encodingDetectionService;

    /** CSS font-family에서 사용하는 폰트 패밀리 이름 목록 */
    private static final String[] CSS_FONT_FAMILIES = {
            "Malgun Gothic", "Noto Sans CJK KR", "sans-serif"
    };

    /**
     * PDF 렌더링에 사용할 폰트 후보 목록 (Regular weight 400).
     * <p>우선순위 순서로 나열하며, 첫 번째로 발견되는 폰트만 등록한다.
     * CJK + Latin Extended를 모두 커버하는 포괄적 폰트를 우선한다.</p>
     */
    private static final String[] REGULAR_FONT_CANDIDATES = {
            // Windows - CJK + Latin Extended 포괄 폰트 (우선)
            "C:/Windows/Fonts/msyh.ttc",          // Microsoft YaHei
            "C:/Windows/Fonts/YuGothR.ttc",        // Yu Gothic Regular
            "C:/Windows/Fonts/meiryo.ttc",         // Meiryo
            // Windows - CJK 전용 (Latin Extended 미지원, 폴백)
            "C:/Windows/Fonts/malgun.ttf",         // Malgun Gothic
            // Linux
            "/usr/share/fonts/truetype/noto/NotoSansCJK-Regular.ttc",
            "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
    };

    /**
     * PDF 렌더링에 사용할 폰트 후보 목록 (Bold weight 700).
     */
    private static final String[] BOLD_FONT_CANDIDATES = {
            "C:/Windows/Fonts/msyhbd.ttc",         // Microsoft YaHei Bold
            "C:/Windows/Fonts/YuGothB.ttc",        // Yu Gothic Bold
            "C:/Windows/Fonts/meiryob.ttc",        // Meiryo Bold
            "C:/Windows/Fonts/malgunbd.ttf",       // Malgun Gothic Bold
            "/usr/share/fonts/truetype/noto/NotoSansCJK-Bold.ttc",
            "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"
    };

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
     * <p>하이퍼링크의 비ASCII 문자를 퍼센트 인코딩하고,
     * CJK 및 Latin Extended 폰트를 등록하여 PDF를 렌더링한다.</p>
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

        // 하이퍼링크의 비ASCII 문자를 퍼센트 인코딩 (PDF 링크 호환성)
        encodeHrefAttributes(jsoupDoc);

        W3CDom w3cDom = new W3CDom();
        org.w3c.dom.Document w3cDoc = w3cDom.fromJsoup(jsoupDoc);

        try (OutputStream os = Files.newOutputStream(target)) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.withW3cDocument(w3cDoc, baseUri);

            // 시스템 폰트에서 CJK + Latin 폴백 폰트 등록
            registerSystemFonts(builder);

            builder.toStream(os);
            builder.run();
        }
    }

    /**
     * HTML 문서 내 모든 하이퍼링크의 href 속성에서 비ASCII 문자를 퍼센트 인코딩한다.
     * <p>OpenHTMLToPDF가 CJK 문자가 포함된 URL(예: {@code https://maps.google.com/maps?q=高松})을
     * PDF 링크로 정상 생성할 수 있도록 한다.</p>
     *
     * @param document Jsoup 문서
     */
    private void encodeHrefAttributes(Document document) {
        for (Element link : document.select("a[href]")) {
            String href = link.attr("href");
            if (!href.isEmpty()) {
                link.attr("href", encodeNonAsciiInUrl(href));
            }
        }
    }

    /**
     * URL 문자열에서 비ASCII 문자를 UTF-8 퍼센트 인코딩한다.
     * <p>ASCII 문자(0~127)는 그대로 유지하고, 비ASCII 문자만 {@code %XX} 형식으로 인코딩한다.
     * 이미 퍼센트 인코딩된 URL은 변경되지 않는다.</p>
     *
     * @param url 원본 URL 문자열
     * @return 비ASCII 문자가 퍼센트 인코딩된 URL
     */
    private String encodeNonAsciiInUrl(String url) {
        boolean hasNonAscii = false;
        for (int i = 0; i < url.length(); i++) {
            if (url.charAt(i) > 127) {
                hasNonAscii = true;
                break;
            }
        }
        if (!hasNonAscii) {
            return url;
        }

        StringBuilder sb = new StringBuilder(url.length() * 2);
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c > 127) {
                byte[] bytes = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
                for (byte b : bytes) {
                    sb.append('%').append(String.format("%02X", b & 0xFF));
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * 시스템에 설치된 폰트를 PDF 렌더러에 등록한다.
     * <p>CJK 폰트를 먼저 등록한 뒤, Latin Extended 폴백 폰트를 동일한 font-family 이름으로
     * 추가 등록한다. OpenHTMLToPDF는 같은 font-family에 여러 폰트가 등록되면
     * 글리프 단위 폴백을 수행하므로, Malgun Gothic에 없는 ō 같은 문자는
     * Arial에서 렌더링된다.</p>
     */
    private void registerSystemFonts(PdfRendererBuilder builder) {
        // 1. CJK 폰트를 먼저 등록 (주 폰트)
        boolean cjkRegistered = registerFontsForAllFamilies(builder, new String[][]{
                {"C:/Windows/Fonts/malgun.ttf", "400"},
                {"C:/Windows/Fonts/malgunbd.ttf", "700"},
                {"/usr/share/fonts/truetype/noto/NotoSansCJK-Regular.ttc", "400"},
                {"/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc", "400"}
        });

        // 2. Latin Extended 폰트를 같은 family에 추가 등록 (글리프 폴백)
        boolean latinRegistered = registerFontsForAllFamilies(builder, new String[][]{
                {"C:/Windows/Fonts/arial.ttf", "400"},
                {"C:/Windows/Fonts/arialbd.ttf", "700"},
                {"/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", "400"},
                {"/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", "700"},
                {"/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf", "400"},
                {"/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf", "700"}
        });

        if (!cjkRegistered) {
            log.warn("No CJK font found. CJK text may not render correctly in PDF.");
        }
        if (!latinRegistered) {
            log.warn("No Latin fallback font found. Extended Latin characters (ō, ü, etc.) may not render correctly in PDF.");
        }
    }

    /**
     * 폰트 파일들을 모든 CSS font-family 이름에 등록한다.
     *
     * @param builder     PDF 렌더러 빌더
     * @param fontConfigs 폰트 파일 경로와 weight 배열 ({경로, weight})
     * @return 하나 이상의 폰트가 등록되었으면 true
     */
    private boolean registerFontsForAllFamilies(PdfRendererBuilder builder, String[][] fontConfigs) {
        boolean registered = false;
        for (String[] config : fontConfigs) {
            Path path = Path.of(config[0]);
            int weight = Integer.parseInt(config[1]);
            if (!Files.exists(path)) {
                continue;
            }
            try {
                for (String family : CSS_FONT_FAMILIES) {
                    builder.useFont(path.toFile(), family, weight,
                            PdfRendererBuilder.FontStyle.NORMAL, true);
                }
                log.debug("Registered font: {} (weight: {})", config[0], weight);
                registered = true;
            } catch (Exception e) {
                log.warn("Failed to register font: {}", config[0], e);
            }
        }
        return registered;
    }
}
