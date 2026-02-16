package com.docconvert.strategy.document;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.strategy.ConversionStrategy;
import com.docconvert.strategy.text.HtmlToPdfStrategy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.text.AttributedCharacterIterator;
import java.text.AttributedString;
import java.util.Base64;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * PPTX 파일을 PDF로 변환하는 전략.
 * <p>Apache POI XSLF로 각 슬라이드를 이미지로 렌더링한 후,
 * OpenHTMLToPDF를 사용하여 슬라이드별 1페이지 PDF로 변환한다.
 * LibreOffice 없이 독립적으로 동작한다.</p>
 *
 * <p>POI의 테마 폰트 해석에서 East Asian 폰트가 비어있는 경우
 * CJK 텍스트에 Arial 같은 비-CJK 폰트가 할당되는 문제를 우회하기 위해,
 * Graphics2D의 drawString 호출을 인터셉트하여 CJK 문자를 표시할 수 없는
 * 폰트를 시스템 CJK 폰트로 교체한다.</p>
 */
@Slf4j
@Component
@Order(0)
@RequiredArgsConstructor
public class PptxToPdfStrategy implements ConversionStrategy {

    private final HtmlToPdfStrategy htmlToPdfStrategy;

    /** 슬라이드 렌더링 스케일 (2.0 = 2배 해상도) */
    private static final double RENDER_SCALE = 2.0;

    /** CJK 폰트 폴백용 시스템 폰트 이름 */
    private static final String CJK_FALLBACK_FONT = findAvailableCjkFont();

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(FileFormat sourceFormat, FileFormat targetFormat) {
        return sourceFormat == FileFormat.PPTX && targetFormat == FileFormat.PDF;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void convert(Path source, Path target, ConversionOptions options) throws ConversionException {
        try (FileInputStream fis = new FileInputStream(source.toFile());
             XMLSlideShow pptx = new XMLSlideShow(fis)) {

            List<XSLFSlide> slides = pptx.getSlides();
            if (slides.isEmpty()) {
                throw new ConversionException(ConversionException.CONVERSION_FAILED,
                        "PowerPoint file has no slides");
            }

            Dimension pageSize = pptx.getPageSize();
            String html = renderSlidesToHtml(slides, pageSize);

            htmlToPdfStrategy.convertHtmlStringToPdf(html, target, source.toUri().toString());

            log.info("PPTX converted to PDF ({} slides): {} -> {}", slides.size(), source, target);
        } catch (ConversionException e) {
            throw e;
        } catch (Exception e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "PPTX to PDF conversion failed: " + e.getMessage(), e);
        }
    }

    /**
     * 슬라이드를 이미지로 렌더링하여 HTML로 조합한다.
     *
     * @param slides   슬라이드 목록
     * @param pageSize 슬라이드 크기
     * @return 완전한 HTML 문서 문자열
     * @throws IOException 이미지 렌더링 실패 시
     */
    private String renderSlidesToHtml(List<XSLFSlide> slides, Dimension pageSize) throws IOException {
        StringBuilder body = new StringBuilder();

        for (int i = 0; i < slides.size(); i++) {
            XSLFSlide slide = slides.get(i);
            String base64Image = renderSlideToBase64(slide, pageSize);

            body.append("<div class=\"slide\">");
            body.append("<img src=\"data:image/png;base64,").append(base64Image).append("\"/>");
            body.append("</div>\n");

            // 마지막 슬라이드가 아니면 페이지 브레이크
            if (i < slides.size() - 1) {
                body.append("<div class=\"page-break\"></div>\n");
            }
        }

        return wrapInHtmlDocument(body.toString());
    }

    /**
     * 단일 슬라이드를 PNG 이미지로 렌더링하여 Base64로 인코딩한다.
     * <p>POI의 테마 폰트 해석 버그로 CJK 텍스트에 비-CJK 폰트가 할당되는 것을
     * CjkFontFallbackGraphics2D 래퍼로 우회한다.</p>
     *
     * @param slide    렌더링할 슬라이드
     * @param pageSize 슬라이드 크기
     * @return Base64 인코딩된 PNG 이미지 문자열
     * @throws IOException 이미지 처리 실패 시
     */
    private String renderSlideToBase64(XSLFSlide slide, Dimension pageSize) throws IOException {
        int width = (int) (pageSize.width * RENDER_SCALE);
        int height = (int) (pageSize.height * RENDER_SCALE);

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D baseGraphics = image.createGraphics();

        try {
            // 렌더링 품질 설정
            baseGraphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            baseGraphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            baseGraphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            baseGraphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            baseGraphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

            // 흰색 배경
            baseGraphics.setColor(Color.WHITE);
            baseGraphics.fillRect(0, 0, width, height);

            // 스케일 적용 후 CJK 폰트 폴백 래퍼로 슬라이드 렌더링
            baseGraphics.scale(RENDER_SCALE, RENDER_SCALE);
            Graphics2D wrappedGraphics = new CjkFontFallbackGraphics2D(baseGraphics);
            slide.draw(wrappedGraphics);
        } finally {
            baseGraphics.dispose();
        }

        // PNG로 인코딩
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, "png", baos);
        return Base64.getEncoder().encodeToString(baos.toByteArray());
    }

    /**
     * 시스템에서 사용 가능한 CJK 폰트를 탐색하여 반환한다.
     *
     * @return 사용 가능한 CJK 폰트 패밀리 이름
     */
    private static String findAvailableCjkFont() {
        java.awt.GraphicsEnvironment ge = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment();
        java.util.Set<String> available = new java.util.HashSet<>(
                java.util.Arrays.asList(ge.getAvailableFontFamilyNames()));

        String[] candidates = {
                "\ub9d1\uc740 \uace0\ub515",  // 맑은 고딕
                "Malgun Gothic", "Yu Gothic", "MS Gothic", "SimSun", "Dialog"
        };
        for (String candidate : candidates) {
            if (available.contains(candidate)) {
                return candidate;
            }
        }
        return "Dialog";
    }

    /**
     * 문자가 CJK(한/중/일) 문자인지 판별한다.
     *
     * @param c 검사할 문자
     * @return CJK 문자이면 true
     */
    private static boolean isCjkCharacter(char c) {
        Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
                || block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
                || block == Character.UnicodeBlock.HANGUL_SYLLABLES
                || block == Character.UnicodeBlock.HANGUL_JAMO
                || block == Character.UnicodeBlock.HANGUL_COMPATIBILITY_JAMO
                || block == Character.UnicodeBlock.KATAKANA
                || block == Character.UnicodeBlock.HIRAGANA
                || block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION
                || block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
                || block == Character.UnicodeBlock.BOPOMOFO;
    }

    /**
     * 텍스트에 CJK 문자가 포함되어 있는지 검사한다.
     *
     * @param text 검사할 문자열
     * @return CJK 문자가 하나라도 포함되어 있으면 true
     */
    private static boolean containsCjk(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (isCjkCharacter(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * HTML 본문을 완전한 HTML 문서로 래핑한다.
     */
    private String wrapInHtmlDocument(String bodyHtml) {
        return """
                <!DOCTYPE html>
                <html lang="ko">
                <head>
                    <meta charset="UTF-8"/>
                    <style>
                        @page { size: A4 landscape; margin: 0; }
                        body { margin: 0; padding: 0; }
                        .slide { width: 100%%; text-align: center; }
                        .slide img { width: 100%%; height: auto; display: block; }
                        .page-break { page-break-after: always; }
                    </style>
                </head>
                <body>
                %s
                </body>
                </html>
                """.formatted(bodyHtml);
    }

    /**
     * POI의 테마 폰트 해석 버그를 우회하는 Graphics2D 래퍼.
     * <p>POI가 PPTX 테마의 {@code <a:ea typeface=""/>} (비어있음)을 해석할 때
     * CJK 텍스트에 Arial 같은 비-CJK 폰트를 할당하는 문제가 있다.
     * 이 래퍼는 drawString 호출을 인터셉트하여, AttributedCharacterIterator에
     * 할당된 폰트가 CJK 문자를 표시할 수 없으면 시스템 CJK 폰트로 교체한다.</p>
     */
    private static class CjkFontFallbackGraphics2D extends Graphics2DDelegate {

        CjkFontFallbackGraphics2D(Graphics2D delegate) {
            super(delegate);
        }

        @Override
        public void drawString(AttributedCharacterIterator iterator, float x, float y) {
            // 텍스트 추출
            StringBuilder textBuilder = new StringBuilder();
            for (char c = iterator.first(); c != AttributedCharacterIterator.DONE; c = iterator.next()) {
                textBuilder.append(c);
            }
            String text = textBuilder.toString();
            iterator.first();

            // CJK 문자가 없으면 그대로 위임
            if (!containsCjk(text)) {
                delegate.drawString(iterator, x, y);
                return;
            }

            // CJK 문자가 포함된 경우: 폰트가 CJK를 지원하는지 확인
            Font attrFont = (Font) iterator.getAttribute(TextAttribute.FONT);
            if (attrFont != null && !attrFont.canDisplay('\ud14c')) {
                // 기존 ACI의 모든 속성을 보존한 채 폰트만 CJK로 교체
                Font cjkFont = new Font(CJK_FALLBACK_FONT, attrFont.getStyle(),
                        attrFont.getSize() > 0 ? attrFont.getSize() : 12);
                AttributedString as = new AttributedString(iterator);
                as.addAttribute(TextAttribute.FONT, cjkFont);
                delegate.drawString(as.getIterator(), x, y);
            } else {
                delegate.drawString(iterator, x, y);
            }
        }

        @Override
        public void drawString(AttributedCharacterIterator iterator, int x, int y) {
            drawString(iterator, (float) x, (float) y);
        }

        @Override
        public java.awt.Graphics create() {
            return new CjkFontFallbackGraphics2D((Graphics2D) delegate.create());
        }
    }

    /**
     * Graphics2D의 모든 메서드를 delegate에 위임하는 기본 래퍼.
     * <p>필요한 메서드만 서브클래스에서 오버라이드할 수 있도록 한다.</p>
     */
    @SuppressWarnings("java:S1186")
    private static class Graphics2DDelegate extends Graphics2D {
        protected final Graphics2D delegate;

        Graphics2DDelegate(Graphics2D delegate) {
            this.delegate = delegate;
        }

        @Override public java.awt.Graphics create() { return new Graphics2DDelegate((Graphics2D) delegate.create()); }
        @Override public void draw(java.awt.Shape s) { delegate.draw(s); }
        @Override public boolean drawImage(java.awt.Image img, java.awt.geom.AffineTransform xform, java.awt.image.ImageObserver obs) { return delegate.drawImage(img, xform, obs); }
        @Override public void drawImage(BufferedImage img, java.awt.image.BufferedImageOp op, int x, int y) { delegate.drawImage(img, op, x, y); }
        @Override public void drawRenderedImage(java.awt.image.RenderedImage img, java.awt.geom.AffineTransform xform) { delegate.drawRenderedImage(img, xform); }
        @Override public void drawRenderableImage(java.awt.image.renderable.RenderableImage img, java.awt.geom.AffineTransform xform) { delegate.drawRenderableImage(img, xform); }
        @Override public void drawString(String str, int x, int y) { delegate.drawString(str, x, y); }
        @Override public void drawString(String str, float x, float y) { delegate.drawString(str, x, y); }
        @Override public void drawString(AttributedCharacterIterator iterator, int x, int y) { delegate.drawString(iterator, x, y); }
        @Override public void drawString(AttributedCharacterIterator iterator, float x, float y) { delegate.drawString(iterator, x, y); }
        @Override public void drawGlyphVector(java.awt.font.GlyphVector g, float x, float y) { delegate.drawGlyphVector(g, x, y); }
        @Override public void fill(java.awt.Shape s) { delegate.fill(s); }
        @Override public boolean hit(java.awt.Rectangle rect, java.awt.Shape s, boolean onStroke) { return delegate.hit(rect, s, onStroke); }
        @Override public java.awt.GraphicsConfiguration getDeviceConfiguration() { return delegate.getDeviceConfiguration(); }
        @Override public void setComposite(java.awt.Composite comp) { delegate.setComposite(comp); }
        @Override public void setPaint(java.awt.Paint paint) { delegate.setPaint(paint); }
        @Override public void setStroke(java.awt.Stroke s) { delegate.setStroke(s); }
        @Override public void setRenderingHint(RenderingHints.Key hintKey, Object hintValue) { delegate.setRenderingHint(hintKey, hintValue); }
        @Override public Object getRenderingHint(RenderingHints.Key hintKey) { return delegate.getRenderingHint(hintKey); }
        @Override public void setRenderingHints(java.util.Map<?, ?> hints) { delegate.setRenderingHints(hints); }
        @Override public void addRenderingHints(java.util.Map<?, ?> hints) { delegate.addRenderingHints(hints); }
        @Override public RenderingHints getRenderingHints() { return delegate.getRenderingHints(); }
        @Override public void translate(int x, int y) { delegate.translate(x, y); }
        @Override public void translate(double tx, double ty) { delegate.translate(tx, ty); }
        @Override public void rotate(double theta) { delegate.rotate(theta); }
        @Override public void rotate(double theta, double x, double y) { delegate.rotate(theta, x, y); }
        @Override public void scale(double sx, double sy) { delegate.scale(sx, sy); }
        @Override public void shear(double shx, double shy) { delegate.shear(shx, shy); }
        @Override public void transform(java.awt.geom.AffineTransform Tx) { delegate.transform(Tx); }
        @Override public void setTransform(java.awt.geom.AffineTransform Tx) { delegate.setTransform(Tx); }
        @Override public java.awt.geom.AffineTransform getTransform() { return delegate.getTransform(); }
        @Override public java.awt.Paint getPaint() { return delegate.getPaint(); }
        @Override public java.awt.Composite getComposite() { return delegate.getComposite(); }
        @Override public void setBackground(Color color) { delegate.setBackground(color); }
        @Override public Color getBackground() { return delegate.getBackground(); }
        @Override public java.awt.Stroke getStroke() { return delegate.getStroke(); }
        @Override public void clip(java.awt.Shape s) { delegate.clip(s); }
        @Override public java.awt.font.FontRenderContext getFontRenderContext() { return delegate.getFontRenderContext(); }
        @Override public Color getColor() { return delegate.getColor(); }
        @Override public void setColor(Color c) { delegate.setColor(c); }
        @Override public void setPaintMode() { delegate.setPaintMode(); }
        @Override public void setXORMode(Color c1) { delegate.setXORMode(c1); }
        @Override public Font getFont() { return delegate.getFont(); }
        @Override public void setFont(Font font) { delegate.setFont(font); }
        @Override public java.awt.FontMetrics getFontMetrics(Font f) { return delegate.getFontMetrics(f); }
        @Override public java.awt.Rectangle getClipBounds() { return delegate.getClipBounds(); }
        @Override public void clipRect(int x, int y, int width, int height) { delegate.clipRect(x, y, width, height); }
        @Override public void setClip(int x, int y, int width, int height) { delegate.setClip(x, y, width, height); }
        @Override public java.awt.Shape getClip() { return delegate.getClip(); }
        @Override public void setClip(java.awt.Shape clip) { delegate.setClip(clip); }
        @Override public void copyArea(int x, int y, int width, int height, int dx, int dy) { delegate.copyArea(x, y, width, height, dx, dy); }
        @Override public void drawLine(int x1, int y1, int x2, int y2) { delegate.drawLine(x1, y1, x2, y2); }
        @Override public void fillRect(int x, int y, int width, int height) { delegate.fillRect(x, y, width, height); }
        @Override public void clearRect(int x, int y, int width, int height) { delegate.clearRect(x, y, width, height); }
        @Override public void drawRoundRect(int x, int y, int width, int height, int arcWidth, int arcHeight) { delegate.drawRoundRect(x, y, width, height, arcWidth, arcHeight); }
        @Override public void fillRoundRect(int x, int y, int width, int height, int arcWidth, int arcHeight) { delegate.fillRoundRect(x, y, width, height, arcWidth, arcHeight); }
        @Override public void drawOval(int x, int y, int width, int height) { delegate.drawOval(x, y, width, height); }
        @Override public void fillOval(int x, int y, int width, int height) { delegate.fillOval(x, y, width, height); }
        @Override public void drawArc(int x, int y, int width, int height, int startAngle, int arcAngle) { delegate.drawArc(x, y, width, height, startAngle, arcAngle); }
        @Override public void fillArc(int x, int y, int width, int height, int startAngle, int arcAngle) { delegate.fillArc(x, y, width, height, startAngle, arcAngle); }
        @Override public void drawPolyline(int[] xPoints, int[] yPoints, int nPoints) { delegate.drawPolyline(xPoints, yPoints, nPoints); }
        @Override public void drawPolygon(int[] xPoints, int[] yPoints, int nPoints) { delegate.drawPolygon(xPoints, yPoints, nPoints); }
        @Override public void fillPolygon(int[] xPoints, int[] yPoints, int nPoints) { delegate.fillPolygon(xPoints, yPoints, nPoints); }
        @Override public boolean drawImage(java.awt.Image img, int x, int y, java.awt.image.ImageObserver observer) { return delegate.drawImage(img, x, y, observer); }
        @Override public boolean drawImage(java.awt.Image img, int x, int y, int width, int height, java.awt.image.ImageObserver observer) { return delegate.drawImage(img, x, y, width, height, observer); }
        @Override public boolean drawImage(java.awt.Image img, int x, int y, Color bgcolor, java.awt.image.ImageObserver observer) { return delegate.drawImage(img, x, y, bgcolor, observer); }
        @Override public boolean drawImage(java.awt.Image img, int x, int y, int width, int height, Color bgcolor, java.awt.image.ImageObserver observer) { return delegate.drawImage(img, x, y, width, height, bgcolor, observer); }
        @Override public boolean drawImage(java.awt.Image img, int dx1, int dy1, int dx2, int dy2, int sx1, int sy1, int sx2, int sy2, java.awt.image.ImageObserver observer) { return delegate.drawImage(img, dx1, dy1, dx2, dy2, sx1, sy1, sx2, sy2, observer); }
        @Override public boolean drawImage(java.awt.Image img, int dx1, int dy1, int dx2, int dy2, int sx1, int sy1, int sx2, int sy2, Color bgcolor, java.awt.image.ImageObserver observer) { return delegate.drawImage(img, dx1, dy1, dx2, dy2, sx1, sy1, sx2, sy2, bgcolor, observer); }
        @Override public void dispose() { delegate.dispose(); }
    }
}
