package com.docconvert.util;

import com.docconvert.model.ConversionException;
import com.docconvert.model.FileFormat;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

/**
 * 업로드된 파일의 유효성을 검증하는 컴포넌트.
 * <p>파일 크기, MIME 타입 교차 검증, 파일명 무독화, 빈 파일 검증 등을 수행한다.</p>
 */
@Slf4j
@Component
public class FileValidator {

    /** 카테고리별 최대 파일 크기 (바이트) */
    private static final Map<FileFormat.Category, Long> MAX_SIZE_MAP = Map.of(
            FileFormat.Category.IMAGE, 50L * 1024 * 1024,       // 50MB
            FileFormat.Category.SPREADSHEET, 100L * 1024 * 1024, // 100MB
            FileFormat.Category.DOCUMENT, 200L * 1024 * 1024,    // 200MB
            FileFormat.Category.TEXT, 50L * 1024 * 1024,          // 50MB
            FileFormat.Category.EBOOK, 200L * 1024 * 1024         // 200MB
    );

    /** 매직 바이트 시그니처 맵 */
    private static final Map<String, byte[]> MAGIC_BYTES = Map.ofEntries(
            Map.entry("pdf", new byte[]{0x25, 0x50, 0x44, 0x46}),       // %PDF
            Map.entry("png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47}), // .PNG
            Map.entry("jpg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
            Map.entry("jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
            Map.entry("gif", new byte[]{0x47, 0x49, 0x46}),              // GIF
            Map.entry("bmp", new byte[]{0x42, 0x4D}),                    // BM
            Map.entry("tiff", new byte[]{0x49, 0x49, 0x2A, 0x00}),      // II*.
            Map.entry("webp", new byte[]{0x52, 0x49, 0x46, 0x46}),      // RIFF
            Map.entry("docx", new byte[]{0x50, 0x4B, 0x03, 0x04}),      // PK (ZIP)
            Map.entry("xlsx", new byte[]{0x50, 0x4B, 0x03, 0x04}),
            Map.entry("pptx", new byte[]{0x50, 0x4B, 0x03, 0x04}),
            Map.entry("hwpx", new byte[]{0x50, 0x4B, 0x03, 0x04}),
            Map.entry("epub", new byte[]{0x50, 0x4B, 0x03, 0x04}),
            Map.entry("odt", new byte[]{0x50, 0x4B, 0x03, 0x04}),
            Map.entry("odp", new byte[]{0x50, 0x4B, 0x03, 0x04}),
            Map.entry("ods", new byte[]{0x50, 0x4B, 0x03, 0x04}),
            Map.entry("doc", new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0}), // OLE2
            Map.entry("xls", new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0}),
            Map.entry("ppt", new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0}),
            Map.entry("hwp", new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0})
    );

    /**
     * 업로드된 파일의 유효성을 검증하고 안전한 파일명을 생성한다.
     *
     * @param file            업로드된 멀티파트 파일
     * @param targetExtension 변환 대상 확장자
     * @return 검증 결과 (안전한 파일명, 소스 포맷)
     * @throws ConversionException 검증 실패 시
     */
    public ValidatedFile validate(MultipartFile file, String targetExtension) {
        // 빈 파일 검증
        if (file.isEmpty()) {
            throw new ConversionException(ConversionException.VALIDATION_FAILED, "Uploaded file is empty");
        }

        // 원본 파일명에서 확장자 추출
        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || !originalFilename.contains(".")) {
            throw new ConversionException(ConversionException.VALIDATION_FAILED,
                    "File must have an extension");
        }
        String sourceExtension = originalFilename.substring(originalFilename.lastIndexOf('.') + 1);

        // 소스/타겟 포맷 확인
        FileFormat sourceFormat;
        FileFormat targetFormat;
        try {
            sourceFormat = FileFormat.fromExtension(sourceExtension);
            targetFormat = FileFormat.fromExtension(targetExtension);
        } catch (IllegalArgumentException e) {
            throw new ConversionException(ConversionException.UNSUPPORTED_FORMAT, e.getMessage());
        }

        // 파일 크기 검증 (카테고리별 차등)
        long maxSize = MAX_SIZE_MAP.getOrDefault(sourceFormat.getCategory(), 200L * 1024 * 1024);
        if (file.getSize() > maxSize) {
            throw new ConversionException(ConversionException.FILE_TOO_LARGE,
                    String.format("File size %d bytes exceeds maximum %d bytes for %s category",
                            file.getSize(), maxSize, sourceFormat.getCategory()));
        }

        // 매직 바이트 교차 검증
        validateMagicBytes(file, sourceExtension);

        // 파일명 무독화 (UUID 치환)
        String safeFilename = UUID.randomUUID() + "." + sourceFormat.getExtension();

        return new ValidatedFile(safeFilename, sourceFormat, targetFormat, originalFilename);
    }

    /**
     * 파일의 매직 바이트를 검증하여 확장자와 실제 파일 타입의 일치 여부를 확인한다.
     */
    private void validateMagicBytes(MultipartFile file, String extension) {
        byte[] expectedMagic = MAGIC_BYTES.get(extension.toLowerCase());
        if (expectedMagic == null) {
            // 매직 바이트가 정의되지 않은 포맷 (TXT, CSV, MD, HTML, RTF 등)은 스킵
            return;
        }

        try (InputStream is = file.getInputStream()) {
            byte[] header = new byte[expectedMagic.length];
            int read = is.read(header);
            if (read < expectedMagic.length) {
                throw new ConversionException(ConversionException.VALIDATION_FAILED,
                        "File is too small to validate magic bytes");
            }
            for (int i = 0; i < expectedMagic.length; i++) {
                if (header[i] != expectedMagic[i]) {
                    throw new ConversionException(ConversionException.VALIDATION_FAILED,
                            "File content does not match declared format: " + extension);
                }
            }
        } catch (IOException e) {
            throw new ConversionException(ConversionException.VALIDATION_FAILED,
                    "Failed to read file for validation: " + e.getMessage());
        }
    }

    /**
     * 검증 완료된 파일 정보를 담는 레코드.
     *
     * @param safeFilename     UUID 기반 안전한 파일명
     * @param sourceFormat     소스 파일 포맷
     * @param targetFormat     타겟 파일 포맷
     * @param originalFilename 원본 파일명
     */
    public record ValidatedFile(
            String safeFilename,
            FileFormat sourceFormat,
            FileFormat targetFormat,
            String originalFilename
    ) {
        /**
         * 변환된 출력 파일의 안전한 파일명을 생성한다.
         *
         * @return 타겟 확장자를 가진 UUID 기반 파일명
         */
        public String getTargetSafeFilename() {
            return UUID.randomUUID() + "." + targetFormat.getExtension();
        }
    }
}
