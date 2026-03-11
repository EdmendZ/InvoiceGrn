package com.edmend.invoicern.manager;

import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

public interface IExtractManager {
    Map<String, Object> extractFields(MultipartFile file, String docType, String ocrEngine) throws Exception;
}
