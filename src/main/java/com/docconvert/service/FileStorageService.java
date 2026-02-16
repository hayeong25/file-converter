package com.docconvert.service;

import com.docconvert.model.ConversionException;
import com.docconvert.util.TempFileManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * 업로드된 파일을 임시 경로에 저장하고 관리하는 서비스.
 * <p>파일명 무독화(UUID 사용)와 Path Traversal 방지를 수행한다.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileStorageService {

    private final TempFileManager tempFileManager;

    /**
     * 업로드된 MultipartFile을 안전한 임시 파일로 저장한다.
     * <p>파일명을 UUID로 치환하고, 저장 경로가 임시 디렉토리 내에 있는지 검증한다.</p>
     *
     * @param file      업로드된 파일
     * @param extension 저장할 파일의 확장자
     * @return 저장된 임시 파일 경로
     * @throws ConversionException 파일 저장 실패 시
     */
    public Path store(MultipartFile file, String extension) {
        try {
            Path tempFile = tempFileManager.createTempFile(UUID.randomUUID().toString(), extension);

            // Path Traversal 방지 검증
            Path normalizedPath = tempFile.normalize();
            if (!normalizedPath.startsWith(tempFileManager.getTempDir().normalize())) {
                throw new SecurityException("Path traversal detected: " + tempFile);
            }

            file.transferTo(tempFile);
            log.debug("File stored: {} ({} bytes)", tempFile, file.getSize());
            return tempFile;
        } catch (IOException e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "Failed to store uploaded file: " + e.getMessage(), e);
        }
    }

    /**
     * 타겟 파일을 위한 임시 파일 경로를 생성한다.
     *
     * @param extension 타겟 파일의 확장자
     * @return 생성된 임시 파일 경로
     * @throws ConversionException 파일 생성 실패 시
     */
    public Path createTargetFile(String extension) {
        try {
            return tempFileManager.createTempFile("converted_" + UUID.randomUUID(), extension);
        } catch (IOException e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "Failed to create target file: " + e.getMessage(), e);
        }
    }

    /**
     * 임시 파일을 삭제한다.
     *
     * @param file 삭제할 파일 경로
     */
    public void cleanup(Path file) {
        tempFileManager.cleanup(file);
    }
}
