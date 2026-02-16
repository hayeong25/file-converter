package com.docconvert.model;

import java.util.HashMap;
import java.util.Map;

/**
 * 지원하는 파일 포맷을 정의하는 열거형.
 * <p>각 포맷은 확장자, MIME 타입, 카테고리 정보를 포함한다.</p>
 */
public enum FileFormat {

    // Document formats
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", Category.DOCUMENT),
    DOC("doc", "application/msword", Category.DOCUMENT),
    PDF("pdf", "application/pdf", Category.DOCUMENT),
    PPTX("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", Category.DOCUMENT),
    PPT("ppt", "application/vnd.ms-powerpoint", Category.DOCUMENT),
    HWP("hwp", "application/x-hwp", Category.DOCUMENT),
    HWPX("hwpx", "application/hwp+zip", Category.DOCUMENT),
    RTF("rtf", "application/rtf", Category.DOCUMENT),
    ODT("odt", "application/vnd.oasis.opendocument.text", Category.DOCUMENT),
    ODP("odp", "application/vnd.oasis.opendocument.presentation", Category.DOCUMENT),

    // Spreadsheet formats
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", Category.SPREADSHEET),
    XLS("xls", "application/vnd.ms-excel", Category.SPREADSHEET),
    CSV("csv", "text/csv", Category.SPREADSHEET),
    ODS("ods", "application/vnd.oasis.opendocument.spreadsheet", Category.SPREADSHEET),

    // Image formats
    PNG("png", "image/png", Category.IMAGE),
    JPG("jpg", "image/jpeg", Category.IMAGE),
    JPEG("jpeg", "image/jpeg", Category.IMAGE),
    BMP("bmp", "image/bmp", Category.IMAGE),
    GIF("gif", "image/gif", Category.IMAGE),
    WEBP("webp", "image/webp", Category.IMAGE),
    TIFF("tiff", "image/tiff", Category.IMAGE),
    SVG("svg", "image/svg+xml", Category.IMAGE),

    // Text formats
    TXT("txt", "text/plain", Category.TEXT),
    MD("md", "text/markdown", Category.TEXT),
    HTML("html", "text/html", Category.TEXT),

    // Ebook formats
    EPUB("epub", "application/epub+zip", Category.EBOOK);

    private final String extension;
    private final String mimeType;
    private final Category category;

    private static final Map<String, FileFormat> EXTENSION_MAP = new HashMap<>();

    static {
        for (FileFormat format : values()) {
            EXTENSION_MAP.put(format.extension.toLowerCase(), format);
        }
    }

    FileFormat(String extension, String mimeType, Category category) {
        this.extension = extension;
        this.mimeType = mimeType;
        this.category = category;
    }

    /**
     * 확장자 문자열로 해당하는 FileFormat을 조회한다.
     *
     * @param ext 파일 확장자 (예: "docx", ".docx")
     * @return 해당하는 FileFormat
     * @throws IllegalArgumentException 지원하지 않는 확장자인 경우
     */
    public static FileFormat fromExtension(String ext) {
        if (ext == null || ext.isBlank()) {
            throw new IllegalArgumentException("Extension must not be null or blank");
        }
        String normalized = ext.toLowerCase().startsWith(".") ? ext.substring(1).toLowerCase() : ext.toLowerCase();
        FileFormat format = EXTENSION_MAP.get(normalized);
        if (format == null) {
            throw new IllegalArgumentException("Unsupported file extension: " + ext);
        }
        return format;
    }

    /**
     * 파일 포맷의 확장자를 반환한다.
     *
     * @return 확장자 문자열 (예: "docx")
     */
    public String getExtension() {
        return extension;
    }

    /**
     * 파일 포맷의 MIME 타입을 반환한다.
     *
     * @return MIME 타입 문자열 (예: "application/pdf")
     */
    public String getMimeType() {
        return mimeType;
    }

    /**
     * 파일 포맷의 카테고리를 반환한다.
     *
     * @return 카테고리 (DOCUMENT, SPREADSHEET, IMAGE, TEXT, EBOOK)
     */
    public Category getCategory() {
        return category;
    }

    /**
     * 파일 포맷의 카테고리를 정의하는 열거형.
     */
    public enum Category {
        DOCUMENT,
        SPREADSHEET,
        IMAGE,
        TEXT,
        EBOOK
    }
}
