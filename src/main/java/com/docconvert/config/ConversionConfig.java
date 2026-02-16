package com.docconvert.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

/**
 * 파일 변환 관련 보안 및 설정을 관리하는 Configuration 클래스.
 * <p>Zip Bomb 방지, XXE 방지 설정 등을 포함한다.</p>
 */
@Slf4j
@Configuration
public class ConversionConfig {

    /**
     * 애플리케이션 시작 시 Apache POI의 Zip Bomb 방지 설정을 적용한다.
     */
    @PostConstruct
    public void configureZipSecurity() {
        // Zip Bomb 방지: 압축 해제 비율 제한
        ZipSecureFile.setMinInflateRatio(0.01);  // 압축률 1% 미만 거부
        ZipSecureFile.setMaxEntrySize(100_000_000); // 엔트리당 100MB
        log.info("Zip security configured: minInflateRatio=0.01, maxEntrySize=100MB");
    }

    /**
     * XXE(XML External Entity) 공격을 방지하는 DocumentBuilderFactory 빈을 등록한다.
     *
     * @return XXE 방지 설정이 적용된 DocumentBuilderFactory
     * @throws ParserConfigurationException 설정 실패 시
     */
    @Bean
    public DocumentBuilderFactory secureDocumentBuilderFactory() throws ParserConfigurationException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();

        // XXE 방지 설정 (XML 파서 기능 URI로, 실제 HTTP 요청이 아님)
        @SuppressWarnings("HttpUrlsUsage")
        String disallowDoctype = "http://apache.org/xml/features/disallow-doctype-decl";
        @SuppressWarnings("HttpUrlsUsage")
        String externalGeneralEntities = "http://xml.org/sax/features/external-general-entities";
        @SuppressWarnings("HttpUrlsUsage")
        String externalParameterEntities = "http://xml.org/sax/features/external-parameter-entities";

        factory.setFeature(disallowDoctype, true);
        factory.setFeature(externalGeneralEntities, false);
        factory.setFeature(externalParameterEntities, false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

        log.info("Secure DocumentBuilderFactory configured (XXE prevention enabled)");
        return factory;
    }
}
