package com.docconvert.strategy.document;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.strategy.ConversionStrategy;
import com.docconvert.strategy.text.HtmlToPdfStrategy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.UnderlinePatterns;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFPicture;
import org.apache.poi.xwpf.usermodel.XWPFPictureData;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;

/**
 * DOCX 파일을 PDF로 변환하는 전략.
 * <p>Apache POI XWPF로 DOCX를 읽어 HTML로 변환한 후,
 * OpenHTMLToPDF를 사용하여 PDF로 렌더링한다.
 * LibreOffice 없이 독립적으로 동작한다.</p>
 */
@Slf4j
@Component
@Order(0)
@RequiredArgsConstructor
public class DocxToPdfStrategy implements ConversionStrategy {

    private final HtmlToPdfStrategy htmlToPdfStrategy;

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(FileFormat sourceFormat, FileFormat targetFormat) {
        return sourceFormat == FileFormat.DOCX && targetFormat == FileFormat.PDF;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void convert(Path source, Path target, ConversionOptions options) throws ConversionException {
        try (FileInputStream fis = new FileInputStream(source.toFile());
             XWPFDocument document = new XWPFDocument(fis)) {

            String html = convertToHtml(document);
            htmlToPdfStrategy.convertHtmlStringToPdf(html, target, source.toUri().toString());

            log.info("DOCX converted to PDF: {} -> {}", source, target);
        } catch (ConversionException e) {
            throw e;
        } catch (Exception e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "DOCX to PDF conversion failed: " + e.getMessage(), e);
        }
    }

    /**
     * XWPFDocument를 HTML 문자열로 변환한다.
     *
     * @param document XWPF 문서 객체
     * @return 완전한 HTML 문서 문자열
     * @throws IOException          이미지 읽기 실패 시
     * @throws InvalidFormatException 이미지 포맷 오류 시
     */
    private String convertToHtml(XWPFDocument document) throws IOException, InvalidFormatException {
        StringBuilder body = new StringBuilder();

        for (IBodyElement element : document.getBodyElements()) {
            if (element instanceof XWPFParagraph paragraph) {
                body.append(convertParagraph(paragraph));
            } else if (element instanceof XWPFTable table) {
                body.append(convertTable(table));
            }
        }

        return wrapInHtmlDocument(body.toString());
    }

    /**
     * 단락을 HTML로 변환한다.
     */
    private String convertParagraph(XWPFParagraph paragraph) throws IOException, InvalidFormatException {
        List<XWPFRun> runs = paragraph.getRuns();
        if (runs == null || runs.isEmpty()) {
            return "<p>&nbsp;</p>\n";
        }

        StringBuilder content = new StringBuilder();
        for (XWPFRun run : runs) {
            content.append(convertRun(run));
        }

        // 내용이 비어 있으면 빈 단락
        if (content.isEmpty()) {
            return "<p>&nbsp;</p>\n";
        }

        String tag = getHtmlTag(paragraph);
        String style = getParagraphStyle(paragraph);

        return "<" + tag + style + ">" + content + "</" + tag + ">\n";
    }

    /**
     * Run(텍스트 단위)을 HTML로 변환한다.
     */
    private String convertRun(XWPFRun run) throws IOException, InvalidFormatException {
        StringBuilder sb = new StringBuilder();

        // 이미지 처리
        List<XWPFPicture> pictures = run.getEmbeddedPictures();
        for (XWPFPicture picture : pictures) {
            sb.append(convertPicture(picture));
        }

        // 텍스트 처리
        String text = run.getText(0);
        if (text != null && !text.isEmpty()) {
            String escaped = escapeHtml(text);
            escaped = applyTextFormatting(escaped, run);
            sb.append(escaped);
        }

        // 줄바꿈 처리
        if (run.getCTR().getBrList() != null && !run.getCTR().getBrList().isEmpty()) {
            sb.append("<br/>");
        }

        return sb.toString();
    }

    /**
     * 텍스트에 서식(굵게, 기울임, 밑줄, 취소선)을 적용한다.
     */
    private String applyTextFormatting(String text, XWPFRun run) {
        if (run.isBold()) {
            text = "<strong>" + text + "</strong>";
        }
        if (run.isItalic()) {
            text = "<em>" + text + "</em>";
        }
        if (run.getUnderline() != UnderlinePatterns.NONE) {
            text = "<u>" + text + "</u>";
        }
        if (run.isStrikeThrough()) {
            text = "<s>" + text + "</s>";
        }

        // 폰트 크기
        int fontSize = run.getFontSizeAsDouble() != null ? run.getFontSizeAsDouble().intValue() : 0;
        String color = run.getColor();
        if (fontSize > 0 || color != null) {
            StringBuilder style = new StringBuilder("style=\"");
            if (fontSize > 0) {
                style.append("font-size:").append(fontSize).append("pt;");
            }
            if (color != null) {
                style.append("color:#").append(color).append(";");
            }
            style.append("\"");
            text = "<span " + style + ">" + text + "</span>";
        }

        return text;
    }

    /**
     * 이미지를 base64 data URI로 변환한다.
     */
    private String convertPicture(XWPFPicture picture) {
        XWPFPictureData pictureData = picture.getPictureData();
        if (pictureData == null) {
            return "";
        }

        String mimeType = getMimeType(pictureData.suggestFileExtension());
        String base64 = Base64.getEncoder().encodeToString(pictureData.getData());

        return "<img src=\"data:" + mimeType + ";base64," + base64
                + "\" style=\"max-width:100%;height:auto;\"/>";
    }

    /**
     * 테이블을 HTML로 변환한다.
     */
    private String convertTable(XWPFTable table) {
        StringBuilder sb = new StringBuilder();
        sb.append("<table>\n");

        List<XWPFTableRow> rows = table.getRows();
        for (int rowIdx = 0; rowIdx < rows.size(); rowIdx++) {
            XWPFTableRow row = rows.get(rowIdx);
            String cellTag = (rowIdx == 0) ? "th" : "td";
            sb.append("<tr>");

            for (XWPFTableCell cell : row.getTableCells()) {
                sb.append("<").append(cellTag).append(">");
                sb.append(escapeHtml(cell.getText()));
                sb.append("</").append(cellTag).append(">");
            }

            sb.append("</tr>\n");
        }

        sb.append("</table>\n");
        return sb.toString();
    }

    /**
     * 단락의 스타일에 따라 HTML 태그를 결정한다.
     */
    private String getHtmlTag(XWPFParagraph paragraph) {
        String style = paragraph.getStyleID();
        if (style == null) return "p";
        return switch (style) {
            case "1", "Heading1" -> "h1";
            case "2", "Heading2" -> "h2";
            case "3", "Heading3" -> "h3";
            case "4", "Heading4" -> "h4";
            default -> "p";
        };
    }

    /**
     * 단락의 정렬 스타일을 CSS로 변환한다.
     */
    private String getParagraphStyle(XWPFParagraph paragraph) {
        ParagraphAlignment alignment = paragraph.getAlignment();
        if (alignment == null || alignment == ParagraphAlignment.LEFT) {
            return "";
        }
        String align = switch (alignment) {
            case CENTER -> "center";
            case RIGHT -> "right";
            case BOTH -> "justify";
            default -> "";
        };
        return align.isEmpty() ? "" : " style=\"text-align:" + align + ";\"";
    }

    /**
     * 파일 확장자에 따른 MIME 타입을 반환한다.
     */
    private String getMimeType(String extension) {
        if (extension == null) return "image/png";
        return switch (extension.toLowerCase()) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "bmp" -> "image/bmp";
            case "tiff", "tif" -> "image/tiff";
            default -> "image/png";
        };
    }

    /**
     * HTML 특수 문자를 이스케이프한다.
     */
    private String escapeHtml(String text) {
        if (text == null || text.isEmpty()) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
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
                        body { font-family: 'Malgun Gothic', 'Noto Sans CJK KR', sans-serif;
                               font-size: 11pt; line-height: 1.6; margin: 20px; }
                        p { margin: 0 0 6px 0; }
                        h1 { font-size: 20pt; margin: 16px 0 8px; }
                        h2 { font-size: 16pt; margin: 14px 0 6px; }
                        h3 { font-size: 13pt; margin: 12px 0 4px; }
                        h4 { font-size: 11pt; margin: 10px 0 4px; }
                        table { border-collapse: collapse; width: 100%%; margin: 10px 0; }
                        th, td { border: 1px solid #999; padding: 6px 8px; text-align: left; }
                        th { background-color: #e8e8e8; font-weight: bold; }
                        img { max-width: 100%%; height: auto; display: block; margin: 8px 0; }
                    </style>
                </head>
                <body>
                %s
                </body>
                </html>
                """.formatted(bodyHtml);
    }
}
