package com.docconvert.strategy.spreadsheet;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.strategy.ConversionStrategy;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * XLSX/XLS 파일을 CSV로 변환하는 전략.
 * <p>Apache POI와 Commons CSV를 사용하며, UTF-8 BOM을 출력하여
 * Excel에서 한국어가 정상적으로 표시되도록 한다.</p>
 */
@Slf4j
@Component
public class XlsxToCsvStrategy implements ConversionStrategy {

    private static final String UTF8_BOM = "\uFEFF";
    private final DataFormatter dataFormatter = new DataFormatter();

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(FileFormat sourceFormat, FileFormat targetFormat) {
        return (sourceFormat == FileFormat.XLSX || sourceFormat == FileFormat.XLS)
                && targetFormat == FileFormat.CSV;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void convert(Path source, Path target, ConversionOptions options) throws ConversionException {
        try (Workbook workbook = WorkbookFactory.create(source.toFile(), null, true)) {
            Sheet sheet = workbook.getSheetAt(0); // 첫 번째 시트만 변환

            try (BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(Files.newOutputStream(target), StandardCharsets.UTF_8));
                 CSVPrinter printer = new CSVPrinter(writer, CSVFormat.DEFAULT)) {

                // UTF-8 BOM 출력 (Excel 호환)
                writer.write(UTF8_BOM);

                for (Row row : sheet) {
                    for (int cn = 0; cn < row.getLastCellNum(); cn++) {
                        Cell cell = row.getCell(cn, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
                        printer.print(getCellValueAsString(cell));
                    }
                    printer.println();
                }
            }

            log.info("XLSX/XLS converted to CSV: {} -> {}", source, target);
        } catch (ConversionException e) {
            throw e;
        } catch (IOException e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "XLSX to CSV conversion failed: " + e.getMessage(), e);
        }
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
}
