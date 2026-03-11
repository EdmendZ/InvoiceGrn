package com.edmend.invoicern.ocr;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 默认 OCR 解析器。
 *
 * 说明：
 * - 统一维护 engine alias
 * - 未命中时回退到 mock，避免空指针导致请求直接失败。
 */
@Component
public class DefaultOcrResolver implements IOcrResolver {
    private final Map<String, Supplier<OcrAdapter>> registry = new HashMap<String, Supplier<OcrAdapter>>();

    public DefaultOcrResolver() {
        registry.put("mock", MockOcrAdapter::new);
        registry.put("tesseract", TesseractOcrAdapter::new);
        registry.put("textract", TextractOcrAdapter::new);
        registry.put("openai", OpenAIVisionOcrAdapter::new);
        registry.put("openai-vision", OpenAIVisionOcrAdapter::new);
        registry.put("qwen", QwenVisionOcrAdapter::new);
        registry.put("qwen-vision", QwenVisionOcrAdapter::new);
        registry.put("gemini", GeminiVisionOcrAdapter::new);
        registry.put("gemini-vision", GeminiVisionOcrAdapter::new);
    }

    @Override
    public OcrAdapter resolve(String engineName) {
        // 输入兼容：大小写 空白容忍
        String key = engineName == null ? "mock" : engineName.trim().toLowerCase();
        Supplier<OcrAdapter> supplier = registry.get(key);
        if (supplier == null) supplier = registry.get("mock");
        return supplier.get();
    }
}
