package com.edmend.invoicern.manager;

import com.edmend.invoicern.model.CompareFileResponse;
import com.edmend.invoicern.ocr.IOcrResolver;
import com.edmend.invoicern.ocr.OcrAdapter;
import com.edmend.invoicern.ocr.OcrExtractResult;
import com.edmend.invoicern.service.CompareService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.util.Map;

/**
 * 文件对账管理器：处理上传文件、OCR 执行、对账结果组装。
 */
@Component
public class CompareManager implements ICompareManager {
    private final CompareService compareService;
    private final IOcrResolver ocrResolver;

    public CompareManager(CompareService compareService, IOcrResolver ocrResolver) {
        this.compareService = compareService;
        this.ocrResolver = ocrResolver;
    }

    /**
     * 运行 invoice + grn 文件对账。
     *
     * 步骤：
     * 1) 上传文件写入临时文件
     * 2) 调 OCR 引擎识别文本
     * 3) CompareService 做文本对账
     * 4) 汇总耗时、token、页数等元信息
     */
    @Override
    public CompareFileResponse runCompare(MultipartFile invoice, MultipartFile grn, String ocrEngine) throws Exception {
        // 注意：先转 temp file 再 OCR，避免 MultipartFile 在多次读取场景下不稳定。
        long t0 = System.currentTimeMillis();

        byte[] invBytes = invoice.getBytes();
        byte[] grnBytes = grn.getBytes();

        File invFile = File.createTempFile("inv-", "-" + safeName(invoice.getOriginalFilename()));
        File grnFile = File.createTempFile("grn-", "-" + safeName(grn.getOriginalFilename()));
        java.nio.file.Files.write(invFile.toPath(), invBytes);
        java.nio.file.Files.write(grnFile.toPath(), grnBytes);

        int invPages = countPages(invFile, invoice.getOriginalFilename());
        int grnPages = countPages(grnFile, grn.getOriginalFilename());

        OcrAdapter adapter = ocrResolver.resolve(ocrEngine);
        OcrExtractResult inv;
        OcrExtractResult grnRes;
        long tInv0 = System.currentTimeMillis();
        try {
            inv = adapter.extractWithMeta(invFile);
        } finally {
            invFile.delete();
        }
        long invoiceMs = System.currentTimeMillis() - tInv0;

        long tGrn0 = System.currentTimeMillis();
        try {
            grnRes = adapter.extractWithMeta(grnFile);
        } finally {
            grnFile.delete();
        }
        long grnMs = System.currentTimeMillis() - tGrn0;

        String invText = inv == null ? "" : String.valueOf(inv.text == null ? "" : inv.text);
        String grnText = grnRes == null ? "" : String.valueOf(grnRes.text == null ? "" : grnRes.text);

        long tCmp0 = System.currentTimeMillis();
        Map<String, Object> compare = compareService.compareText(invText, grnText);
        long cmpMs = System.currentTimeMillis() - tCmp0;

        CompareFileResponse resp = new CompareFileResponse();
        resp.mode = "file+ocr";
        resp.ocrEngine = adapter.name();
        resp.invoiceRawText = invText;
        resp.grnRawText = grnText;
        resp.result = compare;
        resp.invoiceOcrMs = invoiceMs;
        resp.grnOcrMs = grnMs;
        resp.compareMs = cmpMs;
        resp.totalMs = System.currentTimeMillis() - t0;
        resp.promptTokens = nz(inv == null ? null : inv.promptTokens) + nz(grnRes == null ? null : grnRes.promptTokens);
        resp.completionTokens = nz(inv == null ? null : inv.completionTokens) + nz(grnRes == null ? null : grnRes.completionTokens);
        resp.totalTokens = nz(inv == null ? null : inv.totalTokens) + nz(grnRes == null ? null : grnRes.totalTokens);
        resp.invoicePages = invPages;
        resp.grnPages = grnPages;
        resp.totalPages = invPages + grnPages;
        return resp;
    }

    private long nz(Long v) {
        return v == null ? 0L : v.longValue();
    }

    /**
     * PDF 才统计实际页数；图片默认按 1 页处理。
     */
    private int countPages(File f, String originalName) {
        String name = originalName == null ? "" : originalName.toLowerCase();
        if (!name.endsWith(".pdf")) return 1;
        try (PDDocument doc = PDDocument.load(f)) {
            int n = doc.getNumberOfPages();
            return n <= 0 ? 1 : n;
        } catch (Exception e) {
            return 1;
        }
    }

    private String safeName(String s) {
        if (s == null || s.trim().isEmpty()) return "upload.bin";
        return s.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
