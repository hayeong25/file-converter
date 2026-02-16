package com.docconvert.strategy.image;

import com.docconvert.model.ConversionException;
import com.docconvert.model.ConversionOptions;
import com.docconvert.model.FileFormat;
import com.docconvert.strategy.ConversionStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Set;

/**
 * 이미지 포맷 간 상호 변환을 수행하는 전략.
 * <p>PNG, JPG, BMP, GIF, WEBP, TIFF 간의 변환을 지원한다.
 * Java ImageIO와 TwelveMonkeys 플러그인을 활용한다.</p>
 */
@Slf4j
@Component
public class ImageConversionStrategy implements ConversionStrategy {

    private static final Set<FileFormat> SUPPORTED_FORMATS = Set.of(
            FileFormat.PNG, FileFormat.JPG, FileFormat.JPEG,
            FileFormat.BMP, FileFormat.GIF, FileFormat.WEBP, FileFormat.TIFF
    );

    /** 이미지 최대 해상도 (픽셀 수) - 보안: 메모리 폭탄 방지 */
    private static final long MAX_PIXEL_COUNT = 400_000_000L;

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean supports(FileFormat sourceFormat, FileFormat targetFormat) {
        return SUPPORTED_FORMATS.contains(sourceFormat) && SUPPORTED_FORMATS.contains(targetFormat);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void convert(Path source, Path target, ConversionOptions options) throws ConversionException {
        try {
            validateImageResolution(source);

            BufferedImage image = ImageIO.read(source.toFile());
            if (image == null) {
                throw new ConversionException(ConversionException.CONVERSION_FAILED,
                        "Failed to read image file: " + source);
            }

            FileFormat targetFormat = FileFormat.fromExtension(
                    getFileExtension(target.getFileName().toString()));

            // JPG/JPEG는 알파 채널을 지원하지 않으므로 RGB로 변환
            if (targetFormat == FileFormat.JPG || targetFormat == FileFormat.JPEG) {
                image = removeAlphaChannel(image);
                writeWithQuality(image, target, "jpg", options.getImageQuality());
            } else {
                String formatName = getImageIOFormatName(targetFormat);
                boolean written = ImageIO.write(image, formatName, target.toFile());
                if (!written) {
                    throw new ConversionException(ConversionException.CONVERSION_FAILED,
                            "No ImageIO writer found for format: " + formatName);
                }
            }

            log.info("Image converted: {} -> {}", source, target);
        } catch (ConversionException e) {
            throw e;
        } catch (IOException e) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "Image conversion failed: " + e.getMessage(), e);
        }
    }

    /**
     * 이미지 디코딩 전 해상도를 검증하여 메모리 폭탄을 방지한다.
     */
    private void validateImageResolution(Path source) throws IOException {
        try (ImageInputStream iis = ImageIO.createImageInputStream(source.toFile())) {
            if (iis == null) {
                throw new ConversionException(ConversionException.VALIDATION_FAILED,
                        "Cannot create image input stream for: " + source);
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                throw new ConversionException(ConversionException.VALIDATION_FAILED,
                        "No image reader found for: " + source);
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                long pixelCount = (long) width * height;
                if (pixelCount > MAX_PIXEL_COUNT) {
                    throw new ConversionException(ConversionException.VALIDATION_FAILED,
                            String.format("Image resolution %dx%d (%d pixels) exceeds maximum allowed %d pixels",
                                    width, height, pixelCount, MAX_PIXEL_COUNT));
                }
                log.debug("Image resolution validated: {}x{}", width, height);
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * 알파 채널을 제거하고 흰색 배경의 RGB 이미지로 변환한다.
     */
    private BufferedImage removeAlphaChannel(BufferedImage image) {
        if (!image.getColorModel().hasAlpha()) {
            return image;
        }
        BufferedImage rgb = new BufferedImage(
                image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return rgb;
    }

    /**
     * JPG 품질 파라미터를 적용하여 이미지를 저장한다.
     */
    private void writeWithQuality(BufferedImage image, Path target, String formatName, float quality)
            throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(formatName);
        if (!writers.hasNext()) {
            throw new ConversionException(ConversionException.CONVERSION_FAILED,
                    "No ImageIO writer found for format: " + formatName);
        }
        ImageWriter writer = writers.next();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(target.toFile())) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(quality);
            }
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
    }

    /**
     * FileFormat에 대응하는 ImageIO 포맷명을 반환한다.
     */
    private String getImageIOFormatName(FileFormat format) {
        return switch (format) {
            case JPG, JPEG -> "jpg";
            case TIFF -> "tiff";
            case WEBP -> "webp";
            default -> format.getExtension();
        };
    }

    /**
     * 파일명에서 확장자를 추출한다.
     */
    private String getFileExtension(String filename) {
        int dotIndex = filename.lastIndexOf('.');
        return (dotIndex >= 0) ? filename.substring(dotIndex + 1) : "";
    }
}
