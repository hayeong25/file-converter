# 파일 확장자 변환 전략 가이드

> DocConvert 프로젝트에서 Claude가 파일 변환 기능을 구현할 때 따라야 하는 전략 문서

---

## 1. 핵심 원칙

파일 변환 시 반드시 지켜야 하는 **불변 조건(Invariants)**:

| 원칙          | 설명                                   |
|-------------|--------------------------------------|
| **콘텐츠 무결성** | 파일 내용이 절대 깨지거나 삭제되면 안 된다             |
| **이미지 보존**  | 모든 이미지가 원본 그대로 유지되어야 한다              |
| **레이아웃 보존** | 페이지 구조, 표, 정렬, 여백 등이 그대로여야 한다        |
| **인코딩 무결성** | 한국어, 일본어, 중국어 등 모든 언어 인코딩이 깨짐 없어야 한다 |

---

## 2. 변환 카테고리별 권장 라이브러리

### 2.1 문서 포맷 (DOCX, PDF, PPTX, HWP)

#### Apache POI + Apache POI-OOXML

- **지원 포맷**: DOCX, PPTX, XLSX (읽기/쓰기)
- **Gradle 의존성**: `org.apache.poi:poi-ooxml:5.2.5`
- **인코딩**: OOXML의 XML 레이어가 UTF-8 기반이므로 CJK 텍스트 인코딩 보존
- **이미지**: `XWPFPictureData`, `XSLFPictureData`로 바이너리 원본 추출 (재인코딩 없음)
- **레이아웃**: 데이터 모델 라이브러리이므로 구조적 마크업은 보존하나 렌더링은 미지원
- **한계**: PDF 렌더링 불가, SmartArt·OLE 객체 제한, 대용량 파일 메모리 소모

#### docx4j (DOCX → PDF/HTML)

- **Gradle 의존성**: `org.docx4j:docx4j-JAXB-ReferenceImpl:11.4.9`, `org.docx4j:docx4j-export-fo:11.4.9`
- **인코딩**: JAXB 기반 파싱으로 Java String(UTF-16) 처리. PDF 출력 시 CJK 폰트 임베딩 필수
- **이미지**: DOCX에서 원본 해상도 그대로 추출하여 PDF에 삽입 (재압축 없음)
- **레이아웃**: Apache FOP(XSL-FO) 파이프라인 사용. 단락, 표, 머리글/바닥글, 페이지 나누기 처리
- **한계**: MS Word와 픽셀 단위 일치는 불가, 복잡한 레이아웃 편차 가능

#### LibreOffice + jodconverter (최고 충실도)

- **Gradle 의존성**: `org.jodconverter:jodconverter-local:4.4.7`
- **인코딩**: 완전한 유니코드/CJK 지원. **서버에 CJK 폰트 설치 필수** (`fonts-noto-cjk`)
- **이미지**: 원본 품질 그대로 PDF에 렌더링
- **레이아웃**: **오픈소스 중 최고 충실도**. MS Office 레이아웃에 가장 근접
- **한계**: 서버에 LibreOffice 설치 필요 (headless 모드), 프로세스당 단일 스레드
- **동시성**: jodconverter로 LibreOffice 인스턴스 풀링 관리

#### HWP (한글 문서)

- **hwplib** (`kr.dogfoot:hwplib:1.1.1`): HWP 5.0 파싱 가능하나 PDF 렌더링 미지원
- **LibreOffice 7.4+**: HWP import 지원 개선됨 → jodconverter 활용이 가장 실용적
- **한컴 Docs Server**: 상용 라이선스 솔루션 (최고 충실도)

---

### 2.2 스프레드시트 포맷 (XLSX, CSV, ODS)

#### Apache POI (XLSX/XLS)

- 셀 문자열은 Java String으로 처리
- **CSV 출력 시**: UTF-8 + BOM(`\uFEFF`) 프리픽스 필수 (Excel 호환)
- 임베디드 이미지는 `XSSFWorkbook.getAllPictures()`로 추출 가능
- CSV는 텍스트 전용이므로 이미지·서식 손실 불가피

#### OpenCSV / Apache Commons CSV

- **Gradle 의존성**: `com.opencsv:opencsv:5.9` 또는 `org.apache.commons:commons-csv:1.10.0`
- **인코딩 제어**: `InputStreamReader`/`OutputStreamWriter`에 `StandardCharsets.UTF_8` 지정 필수
- Excel용 CSV: UTF-8 BOM 바이트(`0xEF, 0xBB, 0xBF`) 선행 출력

#### XLSX → PDF

- **LibreOffice via jodconverter** 권장 (Java 단독 접근 시 복잡한 레이아웃 처리 취약)

---

### 2.3 이미지 포맷 (PNG, JPG, WEBP, SVG, TIFF)

#### Java ImageIO (기본 내장)

- **지원**: PNG, JPG, BMP, GIF (추가 의존성 없음)
- **무손실 변환**: PNG↔BMP는 무손실. JPG는 항상 손실 (품질 0.85~0.95 권장)
- **DPI 메타데이터**: 소스에서 읽어 타겟에 기록해야 함
- **한계**: WEBP, SVG 미지원

#### TwelveMonkeys ImageIO (확장 포맷)

- **Gradle 의존성**: `com.twelvemonkeys.imageio:imageio-webp:3.10.1`, `com.twelvemonkeys.imageio:imageio-tiff:3.10.1`
- WEBP, TIFF, PSD 등 추가 포맷을 표준 ImageIO SPI에 등록
- `BufferedImage` 파이프라인으로 픽셀 수준 변환

#### Apache Batik (SVG)

- **Gradle 의존성**: `org.apache.xmlgraphics:batik-transcoder:1.17`
- SVG → PNG/JPG 래스터 변환 (설정 가능한 해상도)
- CJK 텍스트 렌더링에 **서버 폰트 설치 필수**

#### Scrimage

- **Gradle 의존성**: `com.sksamuel.scrimage:scrimage-core:4.1.3`, `com.sksamuel.scrimage:scrimage-webp:4.1.3`
- WEBP 출력 지원 (native libwebp 활용)

---

### 2.4 텍스트 포맷 (TXT, Markdown, HTML)

#### 인코딩 감지: ICU4J

- **Gradle 의존성**: `com.ibm.icu:icu4j:74.2`
- TXT 파일은 인코딩 선언이 없으므로 반드시 자동 감지 후 처리
- CJK 인코딩 감지에 가장 정확

#### flexmark-java (Markdown → HTML)

- **Gradle 의존성**: `com.vladsch.flexmark:flexmark-all:0.64.8`
- CommonMark + GFM 완전 지원, CJK 텍스트 정상 처리

#### Jsoup (HTML 처리)

- **Gradle 의존성**: `org.jsoup:jsoup:1.17.2`
- HTML 파싱·조작, 인코딩 감지 내장 (`<meta charset>` 읽기)

#### OpenHTMLToPDF (HTML → PDF)

- **Gradle 의존성**: `com.openhtmltopdf:openhtmltopdf-pdfbox:1.0.10`
- XHTML/CSS를 PDFBox 기반으로 PDF 렌더링
- CJK는 적절한 폰트 임베딩 필요

#### Markdown → PDF 파이프라인

- **Markdown → HTML (flexmark) → PDF (OpenHTMLToPDF)** 방식 권장

---

## 3. 권장 아키텍처

### 3.1 서비스 구조

```
Controller Layer (REST API)
    │
    ▼
ConversionService (오케스트레이터)
    │
    ▼
ConversionStrategyFactory (소스+타겟 포맷 기반 전략 선택)
    │
    ▼
Strategy 구현체:
    ├── DocxToPdfStrategy
    ├── XlsxToCsvStrategy
    ├── ImageConversionStrategy
    ├── HtmlToPdfStrategy
    ├── MarkdownToHtmlStrategy
    ├── LibreOfficeStrategy (범용 폴백)
    └── ...
    │
    ▼
FileStorageService (임시 파일 관리)
```

### 3.2 Strategy 패턴 인터페이스

```java
public interface ConversionStrategy {
    /**
     * 주어진 소스-타겟 변환을 지원하는지 확인한다.
     */
    boolean supports(FileFormat sourceFormat, FileFormat targetFormat);

    /**
     * 소스 파일을 타겟 포맷으로 변환한다.
     */
    void convert(Path source, Path target, ConversionOptions options)
            throws ConversionException;
}
```

### 3.3 ConversionOptions

```java

@Builder
@Getter
public class ConversionOptions {
    @Builder.Default
    private final Charset sourceEncoding = null;          // null = 자동 감지
    @Builder.Default
    private final Charset targetEncoding = StandardCharsets.UTF_8;
    @Builder.Default
    private final float imageQuality = 0.92f;            // 0.0~1.0 (손실 포맷용)
    @Builder.Default
    private final int dpi = 300;                         // 래스터 출력 해상도
    @Builder.Default
    private final boolean embedFonts = true;             // PDF 출력 시 폰트 임베딩
    @Builder.Default
    private final List<String> fontPaths = List.of();    // 추가 폰트 디렉토리
    @Builder.Default
    private final long timeoutSeconds = 300;             // 변환 타임아웃 (초)
    @Builder.Default
    private final long maxFileSizeBytes = 200 * 1024 * 1024; // 최대 파일 크기 (200MB)
}
```

### 3.4 변환 처리 방식

현재 프로젝트는 **DB 없는 단순 동기 변환 서비스**로, 아래 흐름을 따른다:

#### 처리 흐름

```
1. 클라이언트 → POST /api/convert (파일 업로드 + 타겟 포맷 지정)
2. 서버 → 입력 파일 검증 (크기, MIME Type, 매직 바이트)
3. 서버 → Strategy 선택 후 변환 수행
4. 서버 → 변환 결과 파일을 HTTP 응답으로 즉시 반환
5. 서버 → 임시 파일 정리
```

#### 타임아웃 정책

변환이 지나치게 오래 걸리는 경우를 방지하기 위해 포맷별 타임아웃을 설정한다:

| 포맷 카테고리 | 타임아웃 | 이유 |
|---|---|---|
| 문서 (DOCX, PPTX, HWP 등) | 5분 | LibreOffice 변환이 무거울 수 있음 |
| 스프레드시트 (XLSX, XLS) | 3분 | 대용량 시트 처리 시간 |
| 이미지 (PNG, JPG, WEBP 등) | 1분 | 일반적으로 빠름 |
| 텍스트 (TXT, MD, HTML) | 30초 | 경량 처리 |

#### Retry 전략

- LibreOffice 프로세스 크래시 시 최대 2회 재시도
- 재시도 간격: 지수 백오프 (1초 → 2초 → 4초)
- 재시도 대상: 프로세스 크래시, 타임아웃만. 파일 파싱 오류는 재시도 불필요

> **확장 참고**: 향후 대용량 파일이나 동시 사용자가 많아지면, `@Async` + `ThreadPoolTaskExecutor` 기반 비동기 처리 또는 Redis/RabbitMQ 큐 도입을 검토한다.

---

### 3.5 패키지 구조

```
com.docconvert
├── config/
│   ├── LibreOfficeConfig.java
│   └── ConversionConfig.java
├── controller/
│   └── ConversionController.java
├── service/
│   ├── ConversionService.java
│   ├── FileStorageService.java
│   └── EncodingDetectionService.java
├── strategy/
│   ├── ConversionStrategy.java
│   ├── ConversionStrategyFactory.java
│   ├── document/
│   ├── spreadsheet/
│   ├── image/
│   └── text/
├── model/
│   ├── FileFormat.java
│   ├── ConversionOptions.java
│   ├── ConversionResult.java
│   └── ConversionException.java
└── util/
    ├── FontManager.java
    └── TempFileManager.java
```

---

## 4. 변환 지원 매트릭스

| 소스 → 타겟        | 라이브러리                           | 충실도   | 비고                                 |
|----------------|---------------------------------|-------|------------------------------------|
| **문서 포맷**      |                                 |       |                                    |
| DOCX → PDF     | jodconverter (LibreOffice)      | 높음    | 오픈소스 최고 옵션                         |
| DOC → PDF      | jodconverter (LibreOffice)      | 높음    | 구 Word 포맷. LibreOffice가 가장 안정적     |
| DOCX → HTML    | docx4j                          | 중상    | 단순 문서에 적합                          |
| PDF → DOCX     | jodconverter (LibreOffice)      | 중하    | PDF→편집 포맷은 본질적으로 손실. 사용자 경고 필수     |
| PPTX → PDF     | jodconverter (LibreOffice)      | 높음    | 슬라이드 잘 보존                          |
| PPT → PDF      | jodconverter (LibreOffice)      | 높음    | 구 PowerPoint 포맷                    |
| HWP → PDF      | jodconverter (LibreOffice 7.4+) | 중간    | 현재 최선 옵션                           |
| HWPX → PDF     | jodconverter (LibreOffice)      | 중간    | HWP 차세대 XML 포맷. LibreOffice 지원 제한적 |
| RTF → PDF      | jodconverter (LibreOffice)      | 높음    | 레거시 포맷이나 여전히 사용됨                   |
| ODT → PDF      | jodconverter (LibreOffice)      | 매우 높음 | LibreOffice 네이티브 포맷                |
| ODP → PDF      | jodconverter (LibreOffice)      | 매우 높음 | LibreOffice 네이티브 포맷                |
| **스프레드시트**     |                                 |       |                                    |
| XLSX → CSV     | Apache POI + Commons CSV        | 높음    | 텍스트만 (이미지/서식 손실)                   |
| XLSX → PDF     | jodconverter (LibreOffice)      | 높음    | 서식 보존                              |
| XLS → PDF      | jodconverter (LibreOffice)      | 높음    | 구 Excel 포맷                         |
| XLS → XLSX     | jodconverter (LibreOffice)      | 높음    | 포맷 업그레이드                           |
| CSV → XLSX     | Apache POI                      | 높음    | 인코딩 명시 필요                          |
| ODS → XLSX     | jodconverter (LibreOffice)      | 높음    | LibreOffice 네이티브 포맷                |
| **이미지**        |                                 |       |                                    |
| PNG/JPG/BMP ↔  | Java ImageIO + TwelveMonkeys    | 높음    | 무손실 포맷 간 무손실                       |
| WEBP ↔ PNG/JPG | TwelveMonkeys + Scrimage        | 높음    | 쓰기 시 native lib 필요 가능              |
| SVG → PNG/JPG  | Apache Batik                    | 높음    | 텍스트에 폰트 필요. XXE 방지 설정 필수           |
| TIFF ↔ PNG/JPG | TwelveMonkeys                   | 높음    | 다중 페이지 TIFF 주의                     |
| **텍스트/마크업**    |                                 |       |                                    |
| MD → HTML      | flexmark-java                   | 높음    | GFM 완전 지원                          |
| MD → PDF       | flexmark + OpenHTMLToPDF        | 높음    | MD→HTML→PDF 파이프라인                  |
| HTML → PDF     | OpenHTMLToPDF                   | 중상    | CSS 2.1 + 일부 CSS3                  |
| TXT → PDF      | OpenHTMLToPDF (HTML 래핑)         | 높음    | 인코딩 먼저 감지                          |
| **전자책**        |                                 |       |                                    |
| EPUB → PDF     | jodconverter (LibreOffice)      | 중간    | 복잡한 EPUB는 레이아웃 편차 가능               |

> **역방향 변환 참고**: PDF→TXT, HTML→MD 등 역방향 변환은 본질적으로 구조 정보 손실이 크다. PDF는 표시 전용 포맷이므로 편집 가능 포맷으로의 변환(PDF→DOCX 등)은 근사치에 불과하며, 사용자에게 반드시 한계를 안내해야 한다. 현재 매트릭스에 포함되지 않은 역변환은 충실도 보장이 어려워 지원 범위에서 제외한다.

---

## 5. 충실도 보존 Best Practices

### 5.1 인코딩 보존

| 규칙                | 구현 방법                      |
|-------------------|----------------------------|
| 입력 시 항상 인코딩 감지    | ICU4J `CharsetDetector` 사용 |
| 내부 처리는 UTF-8 통일   | 모든 중간 표현을 UTF-8로           |
| 라운드트립 시 소스 인코딩 존중 | 메타데이터에 감지된 인코딩 저장          |
| CSV 출력에 UTF-8 BOM | Excel에서 CJK 깨짐 방지          |
| PDF 출력에 폰트 임베딩    | 항상 `embedFonts = true`     |

### 5.2 이미지 보존

| 규칙             | 구현 방법                             |
|----------------|-----------------------------------|
| 불필요한 재인코딩 금지   | DOCX/PPTX에서 이미지 추출 시 raw bytes 사용 |
| 가능하면 원본 포맷 유지  | PDF 내 PNG는 JPG로 변환하지 않음           |
| JPG 품질 설정 가능하게 | 기본 0.92, 사용자 오버라이드 허용             |
| DPI 메타데이터 보존   | 소스에서 읽어 타겟에 기록                    |
| EXIF 방향 정보 반영  | 변환 전 orientation transform 적용     |

### 5.3 레이아웃 보존

| 규칙                         | 구현 방법                        |
|----------------------------|------------------------------|
| Office→PDF는 LibreOffice 사용 | 복잡한 레이아웃에 최고 충실도             |
| 모든 폰트 임베딩                  | 폰트 대체로 인한 레이아웃 깨짐 방지         |
| 서버에 CJK 폰트 설치              | Docker: `fonts-noto-cjk` 패키지 |
| 대표 문서로 테스트                 | CJK 다수, 이미지 다수, 표 다수 문서      |
| 페이지 크기/방향 보존               | 소스 문서 메타데이터에서 읽기             |

---

## 6. 변환 전후 검증

### 6.1 변환 전 검증

```java
public void validate(Path source, FileFormat declaredFormat) {
    // 1. 파일이 비어있지 않은지 확인
    // 2. 매직 바이트가 선언된 포맷과 일치하는지 확인
    // 3. 파일 헤더 파싱으로 손상 여부 확인
    // 4. 설정된 크기 제한 확인
}
```

### 6.2 변환 후 검증

```java
public void validateOutput(Path output, FileFormat targetFormat) {
    // 1. 출력 파일 존재 및 비어있지 않은지 확인
    // 2. 출력 파일 매직 바이트 확인
    // 3. PDF: 페이지 수 > 0 확인
    // 4. 이미지: 해상도가 합리적인지 확인
}
```

### 6.3 소스 무결성 체크섬

```java
// sha256 구현: MessageDigest 또는 Guava Hashing.sha256() 사용
// 예) HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)))

// 변환 전: 소스 해시
String sourceHash = sha256(sourcePath);

// 변환 후: 소스 미변경 확인
String postHash = sha256(sourcePath);
if (!sourceHash.equals(postHash)) {
    throw new ConversionException("Source file was modified during conversion");
}
```

---

## 7. Gradle 의존성 요약

```groovy
dependencies {
    // Office 문서 처리
    implementation 'org.apache.poi:poi-ooxml:5.2.5'
    implementation 'org.docx4j:docx4j-JAXB-ReferenceImpl:11.4.9'
    implementation 'org.docx4j:docx4j-export-fo:11.4.9'

    // LibreOffice 통합
    implementation 'org.jodconverter:jodconverter-local:4.4.7'

    // PDF 처리
    implementation 'org.apache.pdfbox:pdfbox:3.0.1'
    implementation 'com.openhtmltopdf:openhtmltopdf-pdfbox:1.0.10'

    // CSV
    implementation 'org.apache.commons:commons-csv:1.10.0'

    // 이미지 처리
    implementation 'com.twelvemonkeys.imageio:imageio-webp:3.10.1'
    implementation 'com.twelvemonkeys.imageio:imageio-tiff:3.10.1'
    implementation 'com.sksamuel.scrimage:scrimage-core:4.1.3'
    implementation 'com.sksamuel.scrimage:scrimage-webp:4.1.3'

    // SVG
    implementation 'org.apache.xmlgraphics:batik-transcoder:1.17'

    // Markdown
    implementation 'com.vladsch.flexmark:flexmark-all:0.64.8'

    // HTML 처리
    implementation 'org.jsoup:jsoup:1.17.2'

    // 인코딩 감지
    implementation 'com.ibm.icu:icu4j:74.2'

    // HWP (한글 문서)
    implementation 'kr.dogfoot:hwplib:1.1.1'
}
```

---

## 8. Docker 배포 (LibreOffice 포함)

```dockerfile
FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y \
    libreoffice-core libreoffice-writer libreoffice-calc libreoffice-impress \
    fonts-noto-cjk fonts-noto-color-emoji \
    && rm -rf /var/lib/apt/lists/*
COPY build/libs/docconvert.jar /app/app.jar
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
```

> **핵심**: `fonts-noto-cjk` 패키지가 한국어/일본어/중국어 텍스트의 정상 렌더링을 보장한다.

---

## 9. 주의사항

1. **PDF → DOCX**는 본질적으로 손실이 발생한다. PDF는 표시 포맷이지 편집 포맷이 아니므로, 편집 가능한 구조 재구성은 근사치에 불과하다. 사용자에게 이 한계를 안내해야 한다.

2. **폰트 미설치가 CJK 렌더링 실패의 #1 원인이다.** 서버에 반드시 포괄적인 CJK 폰트 패키지를 설치해야 한다.

3. **LibreOffice는 프로세스당 단일 스레드이다.** 동시 변환을 위해 jodconverter의 LibreOffice 인스턴스 풀을 설정해야 한다. **동시 처리 수는 `port-numbers` 개수로
   결정**되며(포트당 1개 LibreOffice 인스턴스), `max-tasks-per-process`는 프로세스 재시작 전 누적 최대 작업 수이다:
   ```properties
   # 동시 3개 변환 가능 (포트 3개 = 인스턴스 3개)
   jodconverter.local.port-numbers=2002,2003,2004
   # 각 인스턴스가 200개 작업 처리 후 재시작 (메모리 누수 방지)
   jodconverter.local.max-tasks-per-process=200
   ```

4. **임시 파일 정리 필수.** 변환 시 중간 파일이 생성되므로 try-with-resources 또는 스케줄된 정리 작업으로 디스크 공간 고갈을 방지해야 한다.

5. **메모리 관리**: 대용량 XLSX를 POI로 처리하면 힙 메모리를 많이 소모한다. **읽기**에는 `XSSFReader` + SAX 파서(`SheetHandler`)를 사용하고, **쓰기**에는
   `SXSSFWorkbook`(스트리밍 API)을 사용해야 한다. 적절한 JVM 힙 한도도 설정해야 한다.

6. **보안**: 아래 "보안 위협 상세" 섹션 참조.

---

## 10. 보안 위협 상세

파일 변환 서비스는 **사용자가 업로드한 임의의 파일을 서버에서 파싱·처리**하므로 공격 표면이 매우 넓다. 파일 확장자만 신뢰하면 안 되며, 아래 위협 각각에 대해 반드시 방어해야 한다.

### 10.1 Zip Bomb (압축 폭탄)

**위협**: DOCX, XLSX, PPTX는 내부적으로 ZIP 파일이다. 1KB ZIP이 수 GB로 압축 해제되는 악성 파일로 디스크/메모리를 고갈시킬 수 있다.

**방어**:

```java
// Apache POI 설정으로 압축 해제 비율 제한
IOUtils.setByteArrayMaxOverride(100_000_000); // 100MB 제한

// ZIP 엔트리 개수 및 총 크기 검증
ZipSecureFile.setMinInflateRatio(0.01);  // 압축률 1% 미만 거부
ZipSecureFile.setMaxEntrySize(100_000_000); // 엔트리당 100MB
```

### 10.2 XXE (XML External Entity) 공격

**위협**: XML 기반 포맷(DOCX 내부 XML, SVG, HTML, HWPX) 파싱 시 외부 엔티티를 통해 서버의 로컬 파일(`/etc/passwd` 등)을 탈취하거나 내부 네트워크에 요청을 보낼 수 있다.

**방어**:

```java
// 모든 XML 파서에 적용해야 하는 설정
DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

// Apache Batik (SVG) - XXE 취약점이 알려져 있으므로 특히 주의
// SVG 내 <image xlink:href="file:///etc/passwd"/> 같은 참조 차단
```

### 10.3 SSRF (Server-Side Request Forgery)

**위협**: SVG의 `<image href="http://내부서버:8080/...">`나 HTML의 `<img src="http://169.254.169.254/...">`으로 내부 네트워크 스캔 또는 클라우드
메타데이터 탈취가 가능하다.

**방어**:

- SVG/HTML 파싱 시 **외부 URL 리소스 로드를 완전 차단**
- Apache Batik: 커스텀 `UserAgent`로 외부 리소스 요청 차단
- OpenHTMLToPDF: 외부 리소스 없이 인라인 리소스만 허용
- 네트워크 레벨: 변환 서버에서 내부 네트워크로의 아웃바운드 트래픽 차단 (방화벽 규칙)

### 10.4 Path Traversal (경로 탐색)

**위협**: 업로드 파일명에 `../../../etc/passwd` 같은 경로를 삽입하여 서버의 임의 위치에 파일을 쓰거나 읽을 수 있다.

**방어**:

```java
// 파일명 무독화 - 원본 파일명 절대 사용 금지
String safeFilename = UUID.randomUUID() + "." + getExtension(originalFilename);

// 저장 경로가 지정된 디렉토리 내인지 검증
Path resolved = uploadDir.resolve(safeFilename).normalize();
if (!resolved.startsWith(uploadDir)) {
    throw new SecurityException("Path traversal detected");
}
```

### 10.5 매크로 실행

**위협**: DOCM, XLSM, PPTM 등 매크로 포함 문서를 LibreOffice가 열 때 매크로가 실행될 수 있다.

**방어**:

```properties
# LibreOffice 매크로 완전 비활성화 (headless 모드에서도 명시 권장)
# libreoffice --norestore --nofirststartwizard --nologo --headless --convert-to pdf
```

- jodconverter 사용 시 LibreOffice가 headless 모드로 실행되어 매크로가 기본적으로 비활성화되나, **명시적으로 비활성화 설정을 확인**해야 한다
- 매크로 포함 포맷(DOCM, XLSM 등)은 업로드 시 경고를 표시하거나 별도 처리

### 10.6 이미지 메모리 폭탄

**위협**: 극단적 해상도의 이미지(예: 100,000 x 100,000 픽셀)를 업로드하여 `BufferedImage` 생성 시 수십 GB의 메모리를 할당하게 만들 수 있다.

**방어**:

```java
// ImageIO로 이미지를 디코딩하기 전 메타데이터만 먼저 읽기
ImageInputStream iis = ImageIO.createImageInputStream(file);
ImageReader reader = ImageIO.getImageReaders(iis).next();
reader.setInput(iis);
int width = reader.getWidth(0);
int height = reader.getHeight(0);

// 해상도 제한 (예: 최대 20,000 x 20,000)
long pixelCount = (long) width * height;
if (pixelCount > 400_000_000L) {
    throw new ConversionException("Image resolution exceeds maximum allowed");
}
```

### 10.7 MIME Type 교차 검증

**방어**:

```java
// 1단계: 매직 바이트로 실제 파일 타입 감지
String detectedType = Files.probeContentType(path);
// 또는 Apache Tika 사용: new Tika().detect(inputStream)

// 2단계: 확장자에서 기대되는 타입과 비교
String expectedType = MimeTypeMap.get(extension);

// 3단계: 불일치 시 거부
if (!detectedType.equals(expectedType)) {
    throw new SecurityException(
        "File type mismatch: declared=" + expectedType + ", detected=" + detectedType
    );
}
```

### 10.8 보안 체크리스트 요약

| #  | 항목                              | 적용 시점            |
|----|---------------------------------|------------------|
| 1  | 파일 크기 제한 (포맷별 차등)               | 업로드 즉시           |
| 2  | MIME Type 교차 검증 (매직 바이트 vs 확장자) | 업로드 즉시           |
| 3  | 파일명 무독화 (UUID 치환)               | 업로드 즉시           |
| 4  | Path Traversal 검증               | 파일 저장 시          |
| 5  | Zip Bomb 방지 (압축 비율 제한)          | 파일 파싱 시          |
| 6  | XXE 방지 (외부 엔티티 차단)              | XML 파싱 시         |
| 7  | SSRF 방지 (외부 URL 로드 차단)          | SVG/HTML 처리 시    |
| 8  | 이미지 해상도 제한                      | 이미지 디코딩 전        |
| 9  | 매크로 비활성화                        | LibreOffice 변환 시 |
| 10 | 변환 타임아웃 적용                      | 변환 실행 시          |
| 11 | 임시 파일 정리 (finally 블록)           | 변환 완료/실패 후       |

---

## 11. 현재 프로젝트 설정 정합성 분석

> 현재 `build.gradle` 및 프로젝트 상태와 이 전략 문서 간의 불일치 및 주의 사항을 기록한다.

### 11.1 파일 업로드 크기 설정

Spring Boot의 기본 멀티파트 업로드 제한은 **1MB**이다. 문서 변환 서비스에서는 반드시 상향해야 한다:

```yaml
# application.yml
spring:
  servlet:
    multipart:
      max-file-size: 200MB
      max-request-size: 200MB
```

### 11.2 포맷별 파일 크기 제한 권장값

| 포맷 카테고리                  | 권장 최대 크기 | 이유                             |
|--------------------------|----------|--------------------------------|
| 이미지 (PNG, JPG, WEBP 등)   | 50MB     | 메모리 폭탄 위험. 디코딩 시 메모리 급증        |
| 스프레드시트 (XLSX, XLS)       | 100MB    | POI가 힙 메모리 대량 소모               |
| 문서 (DOCX, PPTX, HWP 등)   | 200MB    | LibreOffice가 별도 프로세스이므로 비교적 안전 |
| 텍스트 (TXT, MD, HTML, CSV) | 50MB     | 인메모리 처리                        |
| PDF                      | 200MB    | 페이지 수에 따라 처리 시간 급증             |

### 11.3 Windows 개발 환경 참고사항

현재 **Windows 11**에서 개발 중이다. Docker 없이 로컬 개발 시:

- **LibreOffice 설치 경로**: `C:\Program Files\LibreOffice\program\soffice.exe`
- jodconverter 설정:
  ```yaml
  jodconverter:
    local:
      office-home: "C:/Program Files/LibreOffice"
      enabled: true
  ```
- Windows에서는 `fonts-noto-cjk` 대신 **시스템에 설치된 한글 폰트**(맑은 고딕, 나눔고딕 등)를 사용
- 운영 환경(Linux/Docker)과 폰트 차이로 인한 **레이아웃 미세 차이가 발생**할 수 있으므로, 최종 테스트는 반드시 운영 환경과 동일한 조건에서 수행