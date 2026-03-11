package com.edmend.invoicern.ocr;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Mock OCR 适配器（测试/本地联调用）。
 *
 * 行为：直接读取文件内容作为 OCR 文本返回。
 */
public class MockOcrAdapter implements OcrAdapter {
    @Override
    public String name() {
        return "mock";
    }

    @Override
    public String extractText(File file) throws Exception {
        String name = file.getName().toLowerCase();
        if (name.endsWith(".txt") || name.endsWith(".json") || name.endsWith(".csv")) {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        }
        return "";
    }
}
