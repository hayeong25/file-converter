package com.docconvert.controller;

import com.docconvert.model.ConversionResult;
import com.docconvert.model.FileFormat;
import com.docconvert.service.ConversionService;
import com.docconvert.service.FileStorageService;
import com.docconvert.strategy.ConversionStrategyFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 파일 변환 REST API 컨트롤러.
 * <p>파일 업로드 및 변환, 지원 포맷 조회 엔드포인트를 제공한다.</p>
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ConversionController {

    private final ConversionService conversionService;
    private final FileStorageService fileStorageService;
    private final ConversionStrategyFactory strategyFactory;

    /**
     * 파일을 업로드하고 지정된 포맷으로 변환하여 반환한다.
     *
     * @param file         업로드할 파일
     * @param targetFormat 변환 대상 포맷 확장자 (예: "pdf", "docx")
     * @return 변환된 파일을 스트리밍으로 반환
     */
    @PostMapping("/convert")
    public ResponseEntity<StreamingResponseBody> convert(
            @RequestParam("file") MultipartFile file,
            @RequestParam("targetFormat") String targetFormat) {

        log.info("Conversion request: {} -> {}", file.getOriginalFilename(), targetFormat);

        ConversionResult result = conversionService.convert(file, targetFormat);

        String outputFilename = generateOutputFilename(file.getOriginalFilename(), targetFormat);

        StreamingResponseBody body = outputStream -> {
            try (InputStream is = Files.newInputStream(result.getOutputFile())) {
                is.transferTo(outputStream);
            } finally {
                fileStorageService.cleanup(result.getOutputFile());
            }
        };

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + outputFilename + "\"")
                .header(HttpHeaders.CONTENT_LENGTH, String.valueOf(result.getFileSizeBytes()))
                .contentType(MediaType.parseMediaType(result.getOutputFormat().getMimeType()))
                .body(body);
    }

    /**
     * 지원하는 모든 파일 포맷 목록을 반환한다.
     *
     * @return 카테고리별 포맷 목록
     */
    @GetMapping("/formats")
    public ResponseEntity<Map<String, List<FormatInfo>>> getFormats() {
        Map<String, List<FormatInfo>> formats = Arrays.stream(FileFormat.values())
                .map(f -> new FormatInfo(f.name(), f.getExtension(), f.getMimeType(), f.getCategory().name()))
                .collect(Collectors.groupingBy(FormatInfo::category));

        return ResponseEntity.ok(formats);
    }

    /**
     * 특정 소스 포맷에서 변환 가능한 타겟 포맷 목록을 반환한다.
     *
     * @param sourceFormat 소스 포맷 확장자 (예: "docx")
     * @return 변환 가능한 타겟 포맷 목록
     */
    @GetMapping("/formats/{sourceFormat}/targets")
    public ResponseEntity<List<FormatInfo>> getTargetFormats(@PathVariable String sourceFormat) {
        FileFormat source = FileFormat.fromExtension(sourceFormat);

        List<FormatInfo> targets = Arrays.stream(FileFormat.values())
                .filter(target -> target != source && !target.getMimeType().equals(source.getMimeType()))
                .filter(target -> {
                    try {
                        strategyFactory.getStrategy(source, target);
                        return true;
                    } catch (Exception e) {
                        return false;
                    }
                })
                .map(f -> new FormatInfo(f.name(), f.getExtension(), f.getMimeType(), f.getCategory().name()))
                .toList();

        return ResponseEntity.ok(targets);
    }

    /**
     * 원본 파일명을 기반으로 변환된 파일명을 생성한다.
     */
    private String generateOutputFilename(String originalFilename, String targetExtension) {
        if (originalFilename == null || !originalFilename.contains(".")) {
            return "converted." + targetExtension;
        }
        String baseName = originalFilename.substring(0, originalFilename.lastIndexOf('.'));
        return baseName + "." + targetExtension;
    }

    /**
     * 포맷 정보를 담는 레코드.
     *
     * @param name      포맷명 (enum 이름)
     * @param extension 확장자
     * @param mimeType  MIME 타입
     * @param category  카테고리
     */
    public record FormatInfo(String name, String extension, String mimeType, String category) {
    }
}
