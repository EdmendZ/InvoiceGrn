package com.edmend.invoicern.controller;

import com.edmend.invoicern.common.response.ApiResponse;
import com.edmend.invoicern.manager.ICompareManager;
import com.edmend.invoicern.manager.IExtractManager;
import com.edmend.invoicern.manager.IInvoiceOnlyManager;
import com.edmend.invoicern.model.CompareFileResponse;
import com.edmend.invoicern.model.query.CompareTextQuery;
import com.edmend.invoicern.model.query.SaveExpectedQuery;
import com.edmend.invoicern.model.query.SaveFeedbackQuery;
import com.edmend.invoicern.model.query.ZeemartCompareQuery;
import com.edmend.invoicern.service.CompareService;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/*
 * Web + API controller.
 */
@RestController
public class WebController {
    private final CompareService compareService;
    private final ICompareManager compareManager;
    private final IExtractManager extractManager;
    private final IInvoiceOnlyManager invoiceOnlyManager;

    public WebController(
            CompareService compareService,
            ICompareManager compareManager,
            IExtractManager extractManager,
            IInvoiceOnlyManager invoiceOnlyManager
    ) {
        this.compareService = compareService;
        this.compareManager = compareManager;
        this.extractManager = extractManager;
        this.invoiceOnlyManager = invoiceOnlyManager;
    }

    /**
     * 文本比对接口：默认只比较 invoice 与 grn
     */
    @ResponseBody
    @PostMapping("/api/compare-text")
    public ApiResponse<Map<String, Object>> compareText(@RequestBody CompareTextQuery query) {
        return ApiResponse.success(compareService.compareText(query == null ? "" : query.invoiceText, query == null ? "" : query.grnText));
    }

    /**
     * 结构化字段比对接口：按业务字段做 two-way 对账判断。
     */
    @ResponseBody
    @PostMapping("/api/compare-zeemart")
    public ApiResponse<Map<String, Object>> compareZeemart(@RequestBody ZeemartCompareQuery query) {
        return ApiResponse.success(compareService.compareZeemart(query));
    }


    /**
     * 字段抽取接口：上传单据文件，执行 OCR，并返回结构化字段抽取结果。
     */
    @ResponseBody
    @PostMapping("/api/extract-fields")
    public ApiResponse<Map<String, Object>> extractFields(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "docType", required = false) String docType,
            @RequestParam(value = "doc_type", required = false) String docTypeLegacy,
            @RequestParam(value = "ocrEngine", required = false) String ocrEngine,
            @RequestParam(value = "ocr_engine", required = false) String ocrEngineLegacy
    ) throws Exception {
        String resolvedDocType = firstNonBlank(docType, docTypeLegacy, "invoice");
        String resolvedOcrEngine = firstNonBlank(ocrEngine, ocrEngineLegacy, "tesseract");
        return ApiResponse.success(extractManager.extractFields(file, resolvedDocType, resolvedOcrEngine));
    }

    /** 查询 invoice-only 可用样本目录列表。 */
    @ResponseBody
    @GetMapping("/api/invoice-only/folders")
    public ApiResponse<Map<String, Object>> listInvoiceOnlyFolders() throws Exception {
        return ApiResponse.success(invoiceOnlyManager.listFolders());
    }

    /** 查询指定目录下的样本文件列表（图片/PDF）。 */
    @ResponseBody
    @GetMapping("/api/invoice-only/samples")
    public ApiResponse<Map<String, Object>> listInvoiceOnlySamples(
            @RequestParam(value = "folder", required = false, defaultValue = "invoice_only") String folder
    ) throws Exception {
        return ApiResponse.success(invoiceOnlyManager.listSamples(folder));
    }

    /** 下载/预览 invoice-only 样本原图。 */
    @ResponseBody
    @GetMapping("/api/invoice-only/image/{filename:.+}")
    public ResponseEntity<ByteArrayResource> invoiceOnlyImage(
            @PathVariable("filename") String filename,
            @RequestParam(value = "folder", required = false, defaultValue = "invoice_only") String folder
    ) throws Exception {
        Path p = invoiceOnlyManager.resolveSampleFile(folder, filename);
        String lower = filename.toLowerCase();
        MediaType mt = MediaType.APPLICATION_OCTET_STREAM;
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) mt = MediaType.IMAGE_JPEG;
        else if (lower.endsWith(".png")) mt = MediaType.IMAGE_PNG;
        else if (lower.endsWith(".webp")) mt = MediaType.parseMediaType("image/webp");
        else if (lower.endsWith(".pdf")) mt = MediaType.APPLICATION_PDF;

        byte[] bytes = Files.readAllBytes(p);
        return ResponseEntity.ok()
                .contentType(mt)
                .contentLength(bytes.length)
                .body(new ByteArrayResource(bytes));
    }

    /** 获取样本对应的期望结果（expected json）。 */
    @ResponseBody
    @GetMapping("/api/invoice-only/expected/{filename:.+}")
    public ApiResponse<Map<String, Object>> getInvoiceOnlyExpected(
            @PathVariable("filename") String filename,
            @RequestParam(value = "folder", required = false, defaultValue = "invoice_only") String folder
    ) throws Exception {
        return ApiResponse.success(invoiceOnlyManager.getExpected(folder, filename));
    }

    /** 保存样本对应的期望结果（expected json）。 */
    @ResponseBody
    @PostMapping("/api/invoice-only/expected/{filename:.+}")
    public ApiResponse<Map<String, Object>> saveInvoiceOnlyExpected(
            @PathVariable("filename") String filename,
            @RequestParam(value = "folder", required = false, defaultValue = "invoice_only") String folder,
            @RequestBody SaveExpectedQuery query
    ) throws Exception {
        return ApiResponse.success(invoiceOnlyManager.saveExpected(folder, filename, query == null ? null : query.expected));
    }

    /** 对单个样本运行 qwen-vision OCR 并返回结构化抽取结果。 */
    @ResponseBody
    @PostMapping("/api/invoice-only/run-qwen/{filename:.+}")
    public ApiResponse<Map<String, Object>> runInvoiceOnlyQwen(
            @PathVariable("filename") String filename,
            @RequestParam(value = "folder", required = false, defaultValue = "invoice_only") String folder
    ) throws Exception {
        return ApiResponse.success(invoiceOnlyManager.runQwen(folder, filename));
    }

    /** 保存人工复核反馈（good/fair/poor + comment）。 */
    @ResponseBody
    @PostMapping("/api/invoice-only/feedback/{filename:.+}")
    public ApiResponse<Map<String, Object>> saveInvoiceOnlyFeedback(
            @PathVariable("filename") String filename,
            @RequestParam(value = "folder", required = false, defaultValue = "invoice_only") String folder,
            @RequestBody SaveFeedbackQuery query
    ) throws Exception {
        return ApiResponse.success(invoiceOnlyManager.saveFeedback(
                folder,
                filename,
                query == null ? null : query.rating,
                query == null ? null : query.comment,
                query == null ? null : query.totalMs,
                query == null ? null : query.totalTokens
        ));
    }

    /**
     * Generic file compare API with selectable OCR engine.
     */
    @ResponseBody
    @PostMapping("/api/compare")
    public ApiResponse<CompareFileResponse> compareFile(
            @RequestParam("invoice") MultipartFile invoice,
            @RequestParam(value = "grn", required = false) MultipartFile grn,
            @RequestParam(value = "ocrEngine", required = false) String ocrEngine,
            @RequestParam(value = "ocr_engine", required = false) String ocrEngineLegacy
    ) throws Exception {
        if (grn == null) throw new IllegalArgumentException("grn file is required");
        return ApiResponse.success(compareManager.runCompare(invoice, grn, firstNonBlank(ocrEngine, ocrEngineLegacy, "mock")));
    }

    /** 固定走 tesseract 的图片/PDF 对比接口。 */
    @ResponseBody
    @PostMapping("/api/compare-tesseract")
    public ApiResponse<CompareFileResponse> compareTesseract(
            @RequestParam("invoice") MultipartFile invoice,
            @RequestParam(value = "grn", required = false) MultipartFile grn
    ) throws Exception {
        if (grn == null) throw new IllegalArgumentException("grn file is required");
        return ApiResponse.success(compareManager.runCompare(invoice, grn, "tesseract"));
    }

    /** 固定走 textract 的图片/PDF 对比接口。 */
    @ResponseBody
    @PostMapping("/api/compare-textract")
    public ApiResponse<CompareFileResponse> compareTextract(
            @RequestParam("invoice") MultipartFile invoice,
            @RequestParam(value = "grn", required = false) MultipartFile grn
    ) throws Exception {
        if (grn == null) throw new IllegalArgumentException("grn file is required");
        return ApiResponse.success(compareManager.runCompare(invoice, grn, "textract"));
    }

    /** 固定走模型 OCR 的图片/PDF 对比接口。 */
    @ResponseBody
    @PostMapping("/api/compare-model")
    public ApiResponse<CompareFileResponse> compareModel(
            @RequestParam("invoice") MultipartFile invoice,
            @RequestParam(value = "grn", required = false) MultipartFile grn,
            @RequestParam(value = "modelEngine", required = false) String modelEngine,
            @RequestParam(value = "model_engine", required = false) String modelEngineLegacy
    ) throws Exception {
        if (grn == null) throw new IllegalArgumentException("grn file is required");
        return ApiResponse.success(compareManager.runCompare(invoice, grn, firstNonBlank(modelEngine, modelEngineLegacy, "openai-vision")));
    }

    /** 三模型图片/PDF 对比 benchmark。 */
    @ResponseBody
    @PostMapping("/api/benchmark-models")
    public ApiResponse<Map<String, Object>> benchmarkModels(
            @RequestParam("invoice") MultipartFile invoice,
            @RequestParam(value = "grn", required = false) MultipartFile grn
    ) {
        if (grn == null) throw new IllegalArgumentException("grn file is required");
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("textract", runCompareSafe(invoice, grn, "textract"));
        out.put("openai-vision", runCompareSafe(invoice, grn, "openai-vision"));
        out.put("qwen-vision", runCompareSafe(invoice, grn, "qwen-vision"));
        out.put("gemini-vision", runCompareSafe(invoice, grn, "gemini-vision"));
        return ApiResponse.success(out);
    }

    private Object runCompareSafe(MultipartFile invoice, MultipartFile grn, String engine) {
        try {
            return compareManager.runCompare(invoice, grn, engine);
        } catch (Exception ex) {
            Map<String, Object> err = new HashMap<String, Object>();
            err.put("ok", false);
            err.put("engine", engine);
            err.put("error", String.valueOf(ex.getMessage()));
            return err;
        }
    }

    private String firstNonBlank(String first, String second, String fallback) {
        if (first != null && !first.trim().isEmpty()) return first.trim();
        if (second != null && !second.trim().isEmpty()) return second.trim();
        return fallback;
    }

}
