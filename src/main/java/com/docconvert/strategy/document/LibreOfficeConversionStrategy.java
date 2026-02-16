package com.docconvert.strategy.document;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.strategy.ConversionStrategy;
import lombok.extern.slf4j.Slf4j;
import org.jodconverter.core.DocumentConverter;
import org.jodconverter.core.document.DefaultDocumentFormatRegistry;
import org.jodconverter.core.document.DocumentFormat;
import org.jodconverter.core.office.OfficeException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * LibreOffice(jodconverter)를 사용하여 문서 포맷 변환을 수행하는 전략.
 * <p>DOCX, DOC, PPTX, PPT, HWP, HWPX, RTF, ODT, ODP, EPUB → PDF 및
 * PDF → DOCX, XLS → XLSX, ODS → XLSX, XLSX/XLS → PDF 변환을 지원한다.
 * LibreOffice 프로세스 크래시 시 최대 2회 재시도를 수행한다.</p>
 */
@Slf4j
@Component
public class LibreOfficeConversionStrategy implements ConversionStrategy {

    private static final int MAX_RETRIES = 2;
    private static final long INITIAL_BACKOFF_MS = 1000;

    /** 지원하는 소스→타겟 조합 맵 */
    private static final Map<FileFormat, Set<FileFormat>> SUPPORTED_CONVERSIONS = Map.ofEntries(
            // 문서 → PDF
            Map.entry(FileFormat.DOCX, Set.of(FileFormat.PDF)),
            Map.entry(FileFormat.DOC, Set.of(FileFormat.PDF)),
            Map.entry(FileFormat.PPTX, Set.of(FileFormat.PDF)),
            Map.entry(FileFormat.PPT, Set.of(FileFormat.PDF)),
            Map.entry(FileFormat.HWP, Set.of(FileFormat.PDF)),
            Map.entry(FileFormat.HWPX, Set.of(FileFormat.PDF)),
            Map.entry(FileFormat.RTF, Set.of(FileFormat.PDF)),
            Map.entry(FileFormat.ODT, Set.of(FileFormat.PDF)),
            Map.entry(FileFormat.ODP, Set.of(FileFormat.PDF)),
            Map.entry(FileFormat.EPUB, Set.of(FileFormat.PDF)),
            // PDF → DOCX
            Map.entry(FileFormat.PDF, Set.of(FileFormat.DOCX)),
            // 스프레드시트
            Map.entry(FileFormat.XLS, Set.of(FileFormat.XLSX, FileFormat.PDF)),
            Map.entry(FileFormat.XLSX, Set.of(FileFormat.PDF)),
            Map.entry(FileFormat.ODS, Set.of(FileFormat.XLSX))
    );

    /** FileFormat → jodconverter DocumentFormat 매핑 */
    private static final Map<FileFormat, String> FORMAT_EXTENSION_MAP = Map.ofEntries(
            Map.entry(FileFormat.DOCX, "docx"),
            Map.entry(FileFormat.DOC, "doc"),
            Map.entry(FileFormat.PDF, "pdf"),
            Map.entry(FileFormat.PPTX, "pptx"),
            Map.entry(FileFormat.PPT, "ppt"),
            Map.entry(FileFormat.HWP, "hwp"),
            Map.entry(FileFormat.HWPX, "hwpx"),
            Map.entry(FileFormat.RTF, "rtf"),
            Map.entry(FileFormat.ODT, "odt"),
            Map.entry(FileFormat.ODP, "odp"),
            Map.entry(FileFormat.XLSX, "xlsx"),
            Map.entry(FileFormat.XLS, "xls"),
            Map.entry(FileFormat.ODS, "ods"),
            Map.entry(FileFormat.EPUB, "epub")
    );

    @Nullable
    private final DocumentConverter documentConverter;

    @Autowired
    public LibreOfficeConversionStrategy(@Nullable @Autowired(required = false) DocumentConverter documentConverter) {
        this.documentConverter = documentConverter;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(FileFormat sourceFormat, FileFormat targetFormat) {
        Set<FileFormat> targets = SUPPORTED_CONVERSIONS.get(sourceFormat);
        return targets != null && targets.contains(targetFormat);
    }

    /**
     * {@inheritDoc}
     * <p>LibreOffice 프로세스 크래시 시 지수 백오프로 최대 2회 재시도한다.</p>
     */
    @Override
    public void convert(Path source, Path target, ConversionOptions options) throws ConversionException {
        if (documentConverter == null) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "LibreOffice is not available. Please install LibreOffice and enable jodconverter.");
        }

        FileFormat targetFormat = FileFormat.fromExtension(
                getFileExtension(target.getFileName().toString()));

        DocumentFormat targetDocFormat = getDocumentFormat(targetFormat);
        if (targetDocFormat == null) {
            throw new ConversionException(ConversionException.UNSUPPORTED_FORMAT,
                    "No DocumentFormat found for: " + targetFormat);
        }

        OfficeException lastException = null;
        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            try {
                if (attempt > 0) {
                    long backoffMs = INITIAL_BACKOFF_MS * (1L << (attempt - 1));
                    log.warn("Retrying LibreOffice conversion (attempt {}/{}), backoff {}ms",
                            attempt + 1, MAX_RETRIES + 1, backoffMs);
                    Thread.sleep(backoffMs);
                }

                documentConverter.convert(source.toFile())
                        .to(target.toFile())
                        .as(targetDocFormat)
                        .execute();

                log.info("LibreOffice conversion completed: {} -> {}", source, target);
                return;
            } catch (OfficeException e) {
                lastException = e;
                log.warn("LibreOffice conversion attempt {} failed: {}", attempt + 1, e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ConversionException(ConversionException.CONVERSION_FAILED,
                        "Conversion interrupted during retry backoff", e);
            }
        }

        throw new ConversionException(ConversionException.CONVERSION_FAILED,
                "LibreOffice conversion failed after " + (MAX_RETRIES + 1) + " attempts: "
                        + (lastException != null ? lastException.getMessage() : "unknown error"),
                lastException);
    }

    /**
     * FileFormat에 대응하는 jodconverter DocumentFormat을 반환한다.
     */
    private DocumentFormat getDocumentFormat(FileFormat format) {
        String extension = FORMAT_EXTENSION_MAP.get(format);
        if (extension == null) {
            return null;
        }
        return DefaultDocumentFormatRegistry.getFormatByExtension(extension);
    }

    /**
     * 파일명에서 확장자를 추출한다.
     */
    private String getFileExtension(String filename) {
        int dotIndex = filename.lastIndexOf('.');
        return (dotIndex >= 0) ? filename.substring(dotIndex + 1) : "";
    }
}
