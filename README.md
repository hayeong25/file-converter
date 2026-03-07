# DocConvert

Spring Boot 기반의 무료 온라인 파일 변환 서비스.

다양한 문서, 이미지, 스프레드시트, 텍스트 포맷 간의 변환을 웹 UI와 REST API로 제공한다.

![DocConvert Main](src/main/resources/static/image/main.png)

---

## Tech Stack

- **Java 21** + **Spring Boot 4.0.2**
- **Apache POI** - Office 문서 처리 (DOCX, XLSX, PPTX)
- **jodconverter + LibreOffice** - 범용 문서 변환 (DOC, PPT, HWP, RTF, ODT 등)
- **Apache PDFBox** - PDF 처리
- **OpenHTMLToPDF** - HTML/CSS → PDF 렌더링
- **flexmark-java** - Markdown → HTML 변환
- **TwelveMonkeys ImageIO** - WEBP, TIFF 등 확장 이미지 포맷 지원
- **Apache Batik** - SVG 처리
- **Apache Commons CSV** - CSV 파싱/생성
- **ICU4J** - 문자 인코딩 자동 감지
- **Jsoup** - HTML 파싱 및 정제
- **hwplib** - HWP(한글) 문서 처리
- **Lombok** - 보일러플레이트 코드 제거

---

## Supported Formats

| Category    | Formats                                              |
|-------------|------------------------------------------------------|
| Document    | DOCX, DOC, PDF, PPTX, PPT, HWP, HWPX, RTF, ODT, ODP |
| Spreadsheet | XLSX, XLS, CSV, ODS                                  |
| Image       | PNG, JPG/JPEG, BMP, GIF, WEBP, TIFF, SVG            |
| Text        | TXT, MD, HTML                                        |
| Ebook       | EPUB                                                 |

### Conversion Matrix

| Source → Target              | Engine            |
|------------------------------|-------------------|
| Image ↔ Image (PNG, JPG, BMP, GIF, WEBP, TIFF) | Java ImageIO + TwelveMonkeys |
| MD → HTML                    | flexmark-java     |
| MD → PDF                     | flexmark → OpenHTMLToPDF |
| HTML → PDF                   | OpenHTMLToPDF     |
| TXT → PDF                    | OpenHTMLToPDF     |
| XLSX/XLS → CSV               | Apache POI + Commons CSV |
| CSV → XLSX                   | Commons CSV + Apache POI |
| DOCX → PDF                   | Apache POI + OpenHTMLToPDF |
| PPTX → PDF                   | Apache POI + OpenHTMLToPDF |
| XLSX/XLS → PDF               | Apache POI + OpenHTMLToPDF |
| DOC, PPT, HWP, HWPX, RTF, ODT, ODP, EPUB → PDF | LibreOffice (jodconverter) |
| PDF → DOCX                   | LibreOffice (jodconverter) |
| XLS → XLSX, ODS → XLSX      | LibreOffice (jodconverter) |

---

## Project Structure

```
src/main/
├── java/com/docconvert/
│   ├── config/                          # Configuration
│   │   ├── ConversionConfig.java        # Zip Bomb / XXE 방지 보안 설정
│   │   ├── LazyDocumentConverter.java   # LibreOffice 지연 시작 래퍼
│   │   ├── LibreOfficeConfig.java       # LibreOffice + jodconverter 설정
│   │   └── WebConfig.java               # CORS 설정
│   ├── controller/                      # REST API
│   │   ├── ConversionController.java    # 변환 엔드포인트
│   │   ├── GlobalExceptionHandler.java  # 전역 예외 처리
│   │   └── ErrorResponse.java           # 에러 응답 DTO
│   ├── model/                           # Domain Model
│   │   ├── FileFormat.java              # 지원 포맷 열거형 (28 포맷)
│   │   ├── ConversionOptions.java       # 변환 옵션
│   │   ├── ConversionResult.java        # 변환 결과
│   │   └── ConversionException.java     # 비즈니스 예외
│   ├── scheduler/                       # Scheduler
│   │   └── HealthCheckScheduler.java    # 헬스 체크 스케줄러
│   ├── service/                         # Business Logic
│   │   ├── ConversionService.java       # 변환 오케스트레이터
│   │   ├── FileStorageService.java      # 임시 파일 관리
│   │   └── EncodingDetectionService.java # 인코딩 자동 감지
│   ├── strategy/                        # Strategy Pattern
│   │   ├── ConversionStrategy.java      # 변환 전략 인터페이스
│   │   ├── ConversionStrategyFactory.java # 전략 팩토리
│   │   ├── document/
│   │   │   ├── DocxToPdfStrategy.java   # DOCX → PDF (Apache POI)
│   │   │   ├── PptxToPdfStrategy.java   # PPTX → PDF (Apache POI)
│   │   │   └── LibreOfficeConversionStrategy.java
│   │   ├── image/
│   │   │   └── ImageConversionStrategy.java
│   │   ├── spreadsheet/
│   │   │   ├── XlsxToCsvStrategy.java
│   │   │   ├── XlsxToPdfStrategy.java   # XLSX → PDF (Apache POI)
│   │   │   └── CsvToXlsxStrategy.java
│   │   └── text/
│   │       ├── MarkdownToHtmlStrategy.java
│   │       ├── HtmlToPdfStrategy.java
│   │       ├── MarkdownToPdfStrategy.java
│   │       └── TxtToPdfStrategy.java
│   └── util/                            # Utilities
│       ├── TempFileManager.java         # 임시 파일 라이프사이클 관리
│       ├── ConversionUtils.java         # 변환 공통 유틸리티
│       └── FileValidator.java           # 파일 검증 (크기, 매직바이트, 무독화)
└── resources/
    ├── static/                          # Web UI
    │   ├── index.html                   # 메인 페이지
    │   ├── css/style.css                # 스타일시트
    │   ├── js/app.js                    # 클라이언트 로직
    │   ├── favicon.svg                  # 파비콘
    │   ├── robots.txt                   # 크롤러 설정
    │   └── sitemap.xml                  # 사이트맵
    └── application.yml                  # 애플리케이션 설정
```

---

## API Endpoints

### POST `/api/convert`

파일을 업로드하고 지정된 포맷으로 변환한다.

**Parameters:**
- `file` (multipart) - 변환할 파일
- `targetFormat` (string) - 변환 대상 확장자 (예: `pdf`, `docx`, `png`)

**Response:** 변환된 파일 스트림 (Content-Disposition: attachment)

**Example:**
```bash
curl -X POST http://localhost:8080/api/convert \
  -F "file=@document.docx" \
  -F "targetFormat=pdf" \
  -o document.pdf
```

### GET `/api/formats`

지원하는 모든 파일 포맷 목록을 카테고리별로 반환한다.

### GET `/api/formats/{sourceFormat}/targets`

특정 소스 포맷에서 변환 가능한 타겟 포맷 목록을 반환한다.

**Example:**
```bash
curl http://localhost:8080/api/formats/docx/targets
```

---

## Getting Started

### Prerequisites

- **Java 21+**
- **Gradle 8.x+** (Gradle Wrapper 포함)
- **LibreOffice** (선택) - DOC, PPT, HWP 등 Office 문서 변환에 필요. 미설치 시 해당 포맷 변환만 비활성화됨.

### Build & Run

```bash
# Build
./gradlew clean build

# Run
./gradlew bootRun
```

서버 기동 후 `http://localhost:8080` 에서 웹 UI 및 API를 사용할 수 있다.

### Configuration

`application.yml`에서 다음 설정을 조정할 수 있다:

```yaml
spring:
  servlet:
    multipart:
      max-file-size: 200MB       # 업로드 파일 최대 크기
      max-request-size: 200MB    # 요청 최대 크기

docconvert:
  temp-dir: ${java.io.tmpdir}/docconvert  # 임시 파일 경로
  cleanup-on-startup: true                 # 기동 시 임시 파일 정리
```

LibreOffice 연동 설정 (선택):

```yaml
jodconverter:
  local:
    enabled: true
    office-home: /usr/lib/libreoffice    # LibreOffice 설치 경로
    port-numbers: 2002
    max-tasks-per-process: 200
```

---

## Security

- **Zip Bomb 방지** - Apache POI 압축 해제 비율 제한 (1% 미만 거부, 엔트리당 100MB)
- **XXE 방지** - XML External Entity 공격 차단
- **Path Traversal 방지** - UUID 기반 파일명 무독화 + 경로 정규화 검증
- **Magic Byte 검증** - 파일 확장자와 실제 파일 타입 교차 검증
- **Image Resolution 제한** - 4억 픽셀 초과 이미지 거부 (메모리 폭탄 방지)
- **카테고리별 파일 크기 제한** - IMAGE 50MB, TEXT 50MB, SPREADSHEET 100MB, DOCUMENT/EBOOK 200MB
- **SHA-256 무결성 검증** - 변환 전후 소스 파일 체크섬 비교
- **변환 타임아웃** - 카테고리별 차등 적용 (TEXT 30s, IMAGE 60s, SPREADSHEET 180s, DOCUMENT 300s)

---

## Architecture

- **Strategy Pattern** - 포맷별 변환 로직을 독립된 전략 클래스로 분리. `ConversionStrategyFactory`가 소스-타겟 조합에 맞는 전략을 자동 선택.
- **Pipeline** - 입력 검증 → 임시 저장 → 체크섬 계산 → 전략 선택 → 변환 수행 (타임아웃 적용) → 출력 검증 → 무결성 재검증 → 스트리밍 응답 → 정리
- **Lazy Start** - LibreOffice를 첫 변환 요청 시 지연 시작하여 메모리 사용량 절감
- **Graceful Degradation** - LibreOffice 미설치 시 해당 변환만 비활성화, 나머지 기능은 정상 동작
- **Retry with Backoff** - LibreOffice 프로세스 크래시 시 지수 백오프로 최대 2회 재시도
- **인코딩 자동 감지** - ICU4J를 사용하여 텍스트 파일의 인코딩을 자동 감지 (CJK 호환)
