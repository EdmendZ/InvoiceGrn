package com.edmend.invoicern.controller;

import com.edmend.invoicern.common.web.ApiExceptionHandler;
import com.edmend.invoicern.manager.ICompareManager;
import com.edmend.invoicern.manager.IExtractManager;
import com.edmend.invoicern.manager.IInvoiceOnlyManager;
import com.edmend.invoicern.model.CompareFileResponse;
import com.edmend.invoicern.service.CompareService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.restdocs.AutoConfigureRestDocs;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.restdocs.payload.ResponseFieldsSnippet;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document;
import static org.springframework.restdocs.payload.PayloadDocumentation.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {WebController.class, ApiExceptionHandler.class})
@AutoConfigureRestDocs(outputDir = "target/generated-snippets")
public class WebControllerRestDocsTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CompareService compareService;
    @MockBean
    private ICompareManager compareManager;
    @MockBean
    private IExtractManager extractManager;
    @MockBean
    private IInvoiceOnlyManager invoiceOnlyManager;

    @Test
    void compareText_doc() throws Exception {
        when(compareService.compareText(anyString(), anyString())).thenReturn(sampleCompareResult());

        mockMvc.perform(post("/api/compare-text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"invoiceText\":\"A|Apple|1|10|10\",\"grnText\":\"A|Apple|1|10|10\"}"))
                .andExpect(status().isOk())
                .andDo(document("compare-text", commonEnvelope()));
    }

    @Test
    void compareZeemart_doc() throws Exception {
        when(compareService.compareZeemart(any())).thenReturn(sampleCompareResult());

        mockMvc.perform(post("/api/compare-zeemart")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"supplierName\":\"A\",\"invoiceLines\":[],\"grnLines\":[]}"))
                .andExpect(status().isOk())
                .andDo(document("compare-zeemart", commonEnvelope()));
    }

    @Test
    void compareFile_doc() throws Exception {
        when(compareManager.runCompare(any(), any(), anyString())).thenReturn(sampleCompareFileResponse());

        MockMultipartFile invoice = new MockMultipartFile("invoice", "inv.jpg", "image/jpeg", "a".getBytes());
        MockMultipartFile grn = new MockMultipartFile("grn", "grn.jpg", "image/jpeg", "b".getBytes());

        mockMvc.perform(multipart("/api/compare").file(invoice).file(grn).param("ocrEngine", "qwen-vision"))
                .andExpect(status().isOk())
                .andDo(document("compare-file", commonEnvelope()));
    }

    @Test
    void extractFields_doc() throws Exception {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("mode", "extract+ocr");
        data.put("docType", "invoice");
        data.put("extracted", new LinkedHashMap<String, Object>());
        when(extractManager.extractFields(any(), anyString(), anyString())).thenReturn(data);

        MockMultipartFile file = new MockMultipartFile("file", "inv.jpg", "image/jpeg", "x".getBytes());
        mockMvc.perform(multipart("/api/extract-fields").file(file).param("docType", "invoice").param("ocrEngine", "qwen-vision"))
                .andExpect(status().isOk())
                .andDo(document("extract-fields", commonEnvelope()));
    }

    @Test
    void benchmarkModels_doc() throws Exception {
        when(compareManager.runCompare(any(), any(), anyString())).thenReturn(sampleCompareFileResponse());

        MockMultipartFile invoice = new MockMultipartFile("invoice", "inv.jpg", "image/jpeg", "a".getBytes());
        MockMultipartFile grn = new MockMultipartFile("grn", "grn.jpg", "image/jpeg", "b".getBytes());
        mockMvc.perform(multipart("/api/benchmark-models").file(invoice).file(grn))
                .andExpect(status().isOk())
                .andDo(document("benchmark-models", commonEnvelope()));
    }

    @Test
    void invoiceOnlyFolders_doc() throws Exception {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("folders", Arrays.asList("invoice_only"));
        result.put("defaultFolder", "invoice_only");
        result.put("rootDir", "/tmp/exports/original");
        when(invoiceOnlyManager.listFolders()).thenReturn(result);

        mockMvc.perform(get("/api/invoice-only/folders"))
                .andExpect(status().isOk())
                .andDo(document("invoice-only-folders", commonEnvelope()));
    }

    @Test
    void invoiceOnlySamples_doc() throws Exception {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("filename", "a.jpg");
        row.put("sizeBytes", 123);
        row.put("imageUrl", "/api/invoice-only/image/a.jpg?folder=invoice_only");
        row.put("hasExpected", true);

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("folder", "invoice_only");
        result.put("samples", Arrays.asList(row));
        result.put("baseDir", "/tmp/exports/original/invoice_only");
        when(invoiceOnlyManager.listSamples(anyString())).thenReturn(result);

        mockMvc.perform(get("/api/invoice-only/samples").param("folder", "invoice_only"))
                .andExpect(status().isOk())
                .andDo(document("invoice-only-samples", commonEnvelope()));
    }

    @Test
    void invoiceOnlyImage_doc() throws Exception {
        Path tmp = Files.createTempFile("img-", ".jpg");
        Files.write(tmp, new byte[]{1, 2, 3});
        when(invoiceOnlyManager.resolveSampleFile(anyString(), anyString())).thenReturn(tmp);

        mockMvc.perform(get("/api/invoice-only/image/{filename}", "a.jpg").param("folder", "invoice_only"))
                .andExpect(status().isOk())
                .andDo(document("invoice-only-image"));
    }

    @Test
    void invoiceOnlyExpected_get_doc() throws Exception {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("filename", "a.jpg");
        result.put("exists", true);
        result.put("expected", "{}");
        when(invoiceOnlyManager.getExpected(anyString(), anyString())).thenReturn(result);

        mockMvc.perform(get("/api/invoice-only/expected/{filename}", "a.jpg").param("folder", "invoice_only"))
                .andExpect(status().isOk())
                .andDo(document("invoice-only-expected-get", commonEnvelope()));
    }

    @Test
    void invoiceOnlyExpected_post_doc() throws Exception {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("filename", "a.jpg");
        result.put("savedTo", "/tmp/expected.json");
        result.put("savedToDb", true);
        when(invoiceOnlyManager.saveExpected(anyString(), anyString(), anyString())).thenReturn(result);

        mockMvc.perform(post("/api/invoice-only/expected/{filename}", "a.jpg")
                        .param("folder", "invoice_only")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expected\":\"{}\"}"))
                .andExpect(status().isOk())
                .andDo(document("invoice-only-expected-post", commonEnvelope()));
    }

    @Test
    void invoiceOnlyRunQwen_doc() throws Exception {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("filename", "a.jpg");
        result.put("ocrEngine", "qwen-vision");
        result.put("rawText", "abc");
        result.put("extracted", new LinkedHashMap<String, Object>());
        when(invoiceOnlyManager.runQwen(anyString(), anyString())).thenReturn(result);

        mockMvc.perform(post("/api/invoice-only/run-qwen/{filename}", "a.jpg").param("folder", "invoice_only"))
                .andExpect(status().isOk())
                .andDo(document("invoice-only-run-qwen", commonEnvelope()));
    }

    @Test
    void invoiceOnlyFeedback_doc() throws Exception {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("savedTo", "/tmp/fb.jsonl");
        result.put("savedToDb", true);
        result.put("rating", "good");
        when(invoiceOnlyManager.saveFeedback(anyString(), anyString(), anyString(), anyString(), any(), any())).thenReturn(result);

        mockMvc.perform(post("/api/invoice-only/feedback/{filename}", "a.jpg")
                        .param("folder", "invoice_only")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":\"good\",\"comment\":\"ok\",\"totalMs\":100,\"totalTokens\":200}"))
                .andExpect(status().isOk())
                .andDo(document("invoice-only-feedback", commonEnvelope()));
    }

    private ResponseFieldsSnippet commonEnvelope() {
        return responseFields(
                fieldWithPath("ok").description("是否成功"),
                fieldWithPath("code").description("业务码"),
                fieldWithPath("message").description("提示信息"),
                subsectionWithPath("data").description("业务返回数据"),
                fieldWithPath("error").description("错误对象，成功时为空").optional(),
                fieldWithPath("meta.traceId").description("链路追踪ID"),
                fieldWithPath("meta.timestamp").description("响应时间")
        );
    }

    private Map<String, Object> sampleCompareResult() {
        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        summary.put("decision", "AUTO_PASS");
        summary.put("invoice_lines", 2);
        summary.put("grn_lines", 2);

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("mode", "two-way");
        result.put("summary", summary);
        result.put("discrepancies", Arrays.asList());
        return result;
    }

    private CompareFileResponse sampleCompareFileResponse() {
        CompareFileResponse r = new CompareFileResponse();
        r.mode = "file+ocr";
        r.ocrEngine = "qwen-vision";
        r.invoiceRawText = "abc";
        r.grnRawText = "abc";
        r.result = sampleCompareResult();
        r.invoiceOcrMs = 10;
        r.grnOcrMs = 11;
        r.compareMs = 5;
        r.totalMs = 26;
        return r;
    }
}
