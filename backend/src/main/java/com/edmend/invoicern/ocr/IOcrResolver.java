package com.edmend.invoicern.ocr;

/**
 * OCR 引擎解析接口：将 engineName 映射到具体 OcrAdapter。
 */
public interface IOcrResolver {
    OcrAdapter resolve(String engineName);
}
