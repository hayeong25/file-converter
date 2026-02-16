package com.docconvert.strategy.spreadsheet;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.service.EncodingDetectionService;
import com.docconvert.strategy.ConversionStrategy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * CSV 파일을 XLSX로 변환하는 전략.
 * <p>Commons CSV와 Apache POI를 사용하며, 인코딩 자동 감지를 통해
 * CJK 인코딩 깨짐을 방지한다.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CsvToXlsxStrategy implements ConversionStrategy {

    private final EncodingDetectionService encodingDetectionService;

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(FileFormat sourceFormat, FileFormat targetFormat) {
        return sourceFormat == FileFormat.CSV && targetFormat == FileFormat.XLSX;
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

            try (Reader reader = new InputStreamReader(Files.newInputStream(source), encoding);
                 CSVParser parser = new CSVParser(reader, CSVFormat.DEFAULT);
                 XSSFWorkbook workbook = new XSSFWorkbook()) {

                Sheet sheet = workbook.createSheet("Sheet1");

                int rowNum = 0;
                for (CSVRecord record : parser) {
                    Row row = sheet.createRow(rowNum++);
                    for (int i = 0; i < record.size(); i++) {
                        Cell cell = row.createCell(i);
                        String value = record.get(i);
                        setCellValue(cell, value);
                    }
                }

                // 열 너비 자동 조절 (최대 10개 열)
                int maxCols = Math.min(sheet.getRow(0) != null ? sheet.getRow(0).getLastCellNum() : 0, 10);
                for (int i = 0; i < maxCols; i++) {
                    sheet.autoSizeColumn(i);
                }

                try (OutputStream os = Files.newOutputStream(target)) {
                    workbook.write(os);
                }
            }

            log.info("CSV converted to XLSX: {} -> {}", source, target);
        } catch (ConversionException e) {
            throw e;
        } catch (IOException e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "CSV to XLSX conversion failed: " + e.getMessage(), e);
        }
    }

    /**
     * 문자열 값을 셀에 설정한다. 숫자로 파싱 가능하면 숫자로 설정한다.
     */
    private void setCellValue(Cell cell, String value) {
        if (value == null || value.isEmpty()) {
            cell.setBlank();
            return;
        }
        try {
            double numericValue = Double.parseDouble(value);
            cell.setCellValue(numericValue);
        } catch (NumberFormatException e) {
            cell.setCellValue(value);
        }
    }
}
