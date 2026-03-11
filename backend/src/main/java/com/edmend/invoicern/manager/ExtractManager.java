package com.edmend.invoicern.manager;

import com.edmend.invoicern.ocr.IOcrResolver;
import com.edmend.invoicern.ocr.OcrAdapter;
import com.edmend.invoicern.ocr.OcrExtractResult;
import com.edmend.invoicern.service.CompareService;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 字段抽取管理器：负责单文件 OCR + 调用对账引擎抽取结构化字段。
 */
@Component
public class ExtractManager implements IExtractManager {
    private final CompareService compareService;
    private final IOcrResolver ocrResolver;

    public ExtractManager(CompareService compareService, IOcrResolver ocrResolver) {
        this.compareService = compareService;
        this.ocrResolver = ocrResolver;
    }

    /**
     * 单文件字段抽取：OCR -> 文本抽取 -> 标准结构返回。
     */
    @Override
    public Map<String, Object> extractFields(MultipartFile file, String docType, String ocrEngine) throws Exception {
        long t0 = System.currentTimeMillis();

        byte[] bytes = file.getBytes();
        File tempFile = File.createTempFile("extract-", "-" + safeName(file.getOriginalFilename()));
        java.nio.file.Files.write(tempFile.toPath(), bytes);

        OcrAdapter adapter = ocrResolver.resolve(ocrEngine);
        OcrExtractResult ocr;
        long tOcr0 = System.currentTimeMillis();
        try {
            ocr = adapter.extractWithMeta(tempFile);
        } finally {
            tempFile.delete();
        }
        long ocrMs = System.currentTimeMillis() - tOcr0;

        String rawText = ocr == null ? "" : String.valueOf(ocr.text == null ? "" : ocr.text);
        Map<String, Object> extracted = compareService.extractFields(rawText, docType);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("mode", "extract+ocr");
        out.put("ocrEngine", adapter.name());
        out.put("filename", file.getOriginalFilename());
        out.put("docType", docType);
        out.put("ocrMs", ocrMs);
        out.put("totalMs", System.currentTimeMillis() - t0);
        out.put("promptTokens", nz(ocr == null ? null : ocr.promptTokens));
        out.put("completionTokens", nz(ocr == null ? null : ocr.completionTokens));
        out.put("totalTokens", nz(ocr == null ? null : ocr.totalTokens));
        out.put("rawText", rawText);
        out.put("extracted", extracted);
        return out;
    }

    private long nz(Long v) {
        return v == null ? 0L : v.longValue();
    }

    private String safeName(String s) {
        if (s == null || s.trim().isEmpty()) return "upload.bin";
        return s.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
