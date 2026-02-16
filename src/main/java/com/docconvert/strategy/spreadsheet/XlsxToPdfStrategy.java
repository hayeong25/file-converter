package com.docconvert.strategy.spreadsheet;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.strategy.ConversionStrategy;
import com.docconvert.strategy.text.HtmlToPdfStrategy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * XLSX/XLS 파일을 PDF로 변환하는 전략.
 * <p>Apache POI로 스프레드시트를 읽어 HTML 테이블로 변환한 후,
 * OpenHTMLToPDF를 사용하여 PDF로 렌더링한다.
 * LibreOffice 없이 독립적으로 동작한다.</p>
 */
@Slf4j
@Component
@Order(0)
@RequiredArgsConstructor
public class XlsxToPdfStrategy implements ConversionStrategy {

    private final HtmlToPdfStrategy htmlToPdfStrategy;
    private final DataFormatter dataFormatter = new DataFormatter();

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(FileFormat sourceFormat, FileFormat targetFormat) {
        return (sourceFormat == FileFormat.XLSX || sourceFormat == FileFormat.XLS)
                && targetFormat == FileFormat.PDF;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void convert(Path source, Path target, ConversionOptions options) throws ConversionException {
        try (Workbook workbook = WorkbookFactory.create(source.toFile(), null, true)) {
            StringBuilder htmlBuilder = new StringBuilder();
            htmlBuilder.append(buildHtmlHeader());

            int sheetCount = workbook.getNumberOfSheets();
            for (int s = 0; s < sheetCount; s++) {
                Sheet sheet = workbook.getSheetAt(s);
                if (sheet.getPhysicalNumberOfRows() == 0) {
                    continue;
                }

                if (sheetCount > 1) {
                    htmlBuilder.append("<h2>").append(escapeHtml(sheet.getSheetName())).append("</h2>\n");
                }

                htmlBuilder.append(buildSheetHtml(sheet));
            }

            htmlBuilder.append(buildHtmlFooter());

            htmlToPdfStrategy.convertHtmlStringToPdf(
                    htmlBuilder.toString(), target, source.toUri().toString());

            log.info("XLSX/XLS converted to PDF: {} -> {}", source, target);
        } catch (ConversionException e) {
            throw e;
        } catch (IOException e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "XLSX to PDF conversion failed: " + e.getMessage(), e);
        } catch (Exception e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "XLSX to PDF conversion failed: " + e.getMessage(), e);
        }
    }

    /**
     * 시트를 HTML 테이블로 변환한다.
     *
     * @param sheet 변환할 시트
     * @return HTML 테이블 문자열
     */
    private String buildSheetHtml(Sheet sheet) {
        StringBuilder sb = new StringBuilder();
        sb.append("<table>\n");

        int maxCol = calculateMaxColumn(sheet);
        Set<String> mergedCells = new HashSet<>();
        java.util.Map<String, CellRangeAddress> mergeMap = new java.util.HashMap<>();

        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            for (int r = region.getFirstRow(); r <= region.getLastRow(); r++) {
                for (int c = region.getFirstColumn(); c <= region.getLastColumn(); c++) {
                    if (r == region.getFirstRow() && c == region.getFirstColumn()) {
                        mergeMap.put(r + "," + c, region);
                    } else {
                        mergedCells.add(r + "," + c);
                    }
                }
            }
        }

        for (int rowIdx = 0; rowIdx <= sheet.getLastRowNum(); rowIdx++) {
            Row row = sheet.getRow(rowIdx);
            boolean isFirstRow = (rowIdx == 0);
            String cellTag = isFirstRow ? "th" : "td";

            sb.append("<tr>");
            for (int colIdx = 0; colIdx < maxCol; colIdx++) {
                String key = rowIdx + "," + colIdx;

                if (mergedCells.contains(key)) {
                    continue;
                }

                CellRangeAddress merge = mergeMap.get(key);
                sb.append("<").append(cellTag);
                if (merge != null) {
                    int colspan = merge.getLastColumn() - merge.getFirstColumn() + 1;
                    int rowspan = merge.getLastRow() - merge.getFirstRow() + 1;
                    if (colspan > 1) sb.append(" colspan=\"").append(colspan).append("\"");
                    if (rowspan > 1) sb.append(" rowspan=\"").append(rowspan).append("\"");
                }
                sb.append(">");

                Cell cell = (row != null) ? row.getCell(colIdx) : null;
                sb.append(escapeHtml(getCellValueAsString(cell)));

                sb.append("</").append(cellTag).append(">");
            }
            sb.append("</tr>\n");
        }

        sb.append("</table>\n");
        return sb.toString();
    }

    /**
     * 시트의 최대 열 수를 계산한다.
     */
    private int calculateMaxColumn(Sheet sheet) {
        int maxCol = 0;
        for (int i = 0; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row != null && row.getLastCellNum() > maxCol) {
                maxCol = row.getLastCellNum();
            }
        }
        return maxCol;
    }

    /**
     * 셀 값을 문자열로 변환한다.
     */
    private String getCellValueAsString(Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType cellType = cell.getCellType();
        if (cellType == CellType.FORMULA) {
            cellType = cell.getCachedFormulaResultType();
        }
        return switch (cellType) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield dataFormatter.formatCellValue(cell);
                }
                double value = cell.getNumericCellValue();
                if (value == Math.floor(value) && !Double.isInfinite(value)) {
                    yield String.valueOf((long) value);
                }
                yield String.valueOf(value);
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case BLANK -> "";
            default -> dataFormatter.formatCellValue(cell);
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
     * PDF 렌더링용 HTML 헤더를 생성한다.
     */
    private String buildHtmlHeader() {
        return """
                <!DOCTYPE html>
                <html lang="ko">
                <head>
                    <meta charset="UTF-8"/>
                    <style>
                        @page { size: A4 landscape; margin: 15mm; }
                        body { font-family: 'Malgun Gothic', 'Noto Sans CJK KR', sans-serif; font-size: 9pt; }
                        h2 { font-size: 12pt; margin: 16px 0 8px; }
                        table { border-collapse: collapse; width: 100%%; table-layout: auto; }
                        th, td { border: 1px solid #999; padding: 4px 6px; text-align: left; word-wrap: break-word; }
                        th { background-color: #e8e8e8; font-weight: bold; }
                        tr:nth-child(even) td { background-color: #f9f9f9; }
                    </style>
                </head>
                <body>
                """;
    }

    /**
     * HTML 푸터를 생성한다.
     */
    private String buildHtmlFooter() {
        return """
                </body>
                </html>
                """;
    }
}
