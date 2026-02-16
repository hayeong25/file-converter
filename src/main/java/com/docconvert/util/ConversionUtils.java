package com.docconvert.util;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;

/**
 * 파일 변환 전략에서 공통으로 사용하는 유틸리티 메서드를 제공한다.
 * <p>HTML 이스케이프, 셀 값 변환, 파일 확장자 추출 등의 기능을 포함한다.</p>
 */
public final class ConversionUtils {

    private ConversionUtils() {
        // 유틸리티 클래스 인스턴스 생성 방지
    }

    /**
     * HTML 특수 문자를 이스케이프한다.
     *
     * @param text 이스케이프할 문자열
     * @return 이스케이프된 문자열 (null 또는 빈 문자열이면 빈 문자열 반환)
     */
    public static String escapeHtml(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /**
     * Apache POI 셀 값을 문자열로 변환한다.
     * <p>수식 셀은 캐시된 결과값을 사용하며, 숫자 셀은 정수/실수를 구분한다.
     * 날짜 셀은 DataFormatter를 사용하여 포맷팅한다.</p>
     *
     * @param cell          변환할 셀 (null 허용)
     * @param dataFormatter 날짜/숫자 포맷팅에 사용할 DataFormatter
     * @return 셀 값의 문자열 표현 (null 셀이면 빈 문자열)
     */
    public static String getCellValueAsString(Cell cell, DataFormatter dataFormatter) {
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
     * 파일명에서 확장자를 추출한다.
     *
     * @param filename 파일명 (예: "document.pdf")
     * @return 확장자 문자열 (예: "pdf"), 확장자가 없으면 빈 문자열
     */
    public static String getFileExtension(String filename) {
        if (filename == null) {
            return "";
        }
        int dotIndex = filename.lastIndexOf('.');
        return (dotIndex >= 0) ? filename.substring(dotIndex + 1) : "";
    }
}
