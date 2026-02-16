package com.docconvert.strategy.document;

import com.docconvert.config.LazyDocumentConverter;
import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.strategy.ConversionStrategy;
import com.docconvert.util.ConversionUtils;
import org.jodconverter.core.DocumentConverter;
import org.jodconverter.core.document.DefaultDocumentFormatRegistry;
import org.jodconverter.core.document.DocumentFormat;
import org.jodconverter.core.office.OfficeException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * LibreOffice(jodconverter)를 사용하여 문서 포맷 변환을 수행하는 전략.
 * <p>DOCX, DOC, PPTX, PPT, HWP, HWPX, RTF, ODT, ODP, EPUB → PDF 및
 * PDF → DOCX, XLS → XLSX, ODS → XLSX, XLSX/XLS → PDF 변환을 지원한다.
 * LibreOffice 프로세스는 변환 요청 시에만 시작되며,
 * 유휴 시간 초과 시 자동 종료되어 메모리를 절약한다.
 * 프로세스 크래시 시 최대 2회 재시도를 수행한다.</p>
 */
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

    private final LazyDocumentConverter lazyDocumentConverter;

    /**
     * LibreOfficeConversionStrategy 생성자.
     *
     * @param lazyDocumentConverter LibreOffice 지연 로딩 래퍼 (미설치 시 null)
     */
    @Autowired
    public LibreOfficeConversionStrategy(@Autowired(required = false) LazyDocumentConverter lazyDocumentConverter) {
        this.lazyDocumentConverter = lazyDocumentConverter;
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
     * <p>LibreOffice 프로세스를 온디맨드로 시작하고, 변환 완료 후 유휴 타이머를 재설정한다.
     * 프로세스 크래시 시 지수 백오프로 최대 2회 재시도한다.</p>
     */
    @Override
    public void convert(Path source, Path target, ConversionOptions options) throws ConversionException {
        if (lazyDocumentConverter == null) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "LibreOffice is not available. Please install LibreOffice and enable jodconverter.");
        }

        FileFormat targetFormat = FileFormat.fromExtension(
                ConversionUtils.getFileExtension(target.getFileName().toString()));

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
                    Thread.sleep(backoffMs);
                }

                DocumentConverter converter = lazyDocumentConverter.acquire();
                try {
                    converter.convert(source.toFile())
                            .to(target.toFile())
                            .as(targetDocFormat)
                            .execute();
                } finally {
                    lazyDocumentConverter.release();
                }

                return;
            } catch (OfficeException e) {
                lastException = e;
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
     *
     * @param format 변환 대상 파일 포맷
     * @return DocumentFormat 인스턴스 (매핑 없으면 null)
     */
    private DocumentFormat getDocumentFormat(FileFormat format) {
        String extension = FORMAT_EXTENSION_MAP.get(format);
        if (extension == null) {
            return null;
        }
        return DefaultDocumentFormatRegistry.getFormatByExtension(extension);
    }
}
