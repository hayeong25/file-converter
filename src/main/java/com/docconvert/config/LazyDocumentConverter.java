package com.docconvert.config;

import org.jodconverter.core.DocumentConverter;
import org.jodconverter.core.office.OfficeException;

/**
 * LibreOffice DocumentConverter의 지연 로딩 래퍼.
 * <p>변환 요청 시에만 LibreOffice 프로세스를 시작하고,
 * 작업 완료 후 유휴 타임아웃에 따라 자동 종료하여 메모리를 절약한다.</p>
 */
public class LazyDocumentConverter {

    private final LibreOfficeConfig config;

    LazyDocumentConverter(LibreOfficeConfig config) {
        this.config = config;
    }

    /**
     * LibreOffice 프로세스를 시작(또는 재사용)하고 DocumentConverter를 반환한다.
     * <p>사용 후 반드시 {@link #release()}를 호출하여 유휴 타이머를 재설정해야 한다.</p>
     *
     * @return DocumentConverter 인스턴스
     * @throws OfficeException LibreOffice 시작 실패 시
     */
    public DocumentConverter acquire() throws OfficeException {
        return config.acquireConverter();
    }

    /**
     * 변환 작업 완료 후 호출하여 유휴 타임아웃을 재설정한다.
     */
    public void release() {
        config.releaseConverter();
    }
}
