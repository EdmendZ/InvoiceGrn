package com.edmend.invoicern.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Gemini vision OCR adapter via Google Generative Language API.
 */
/**
 * Gemini Vision OCR 适配器。
 *
 * 设计点：
 * - 优先拉取可用模型并缓存，避免硬编码导致模型下线时失败。
 * - 统一输出结构化行文本，兼容后续 parse 流程。
 */
public class GeminiVisionOcrAdapter implements OcrAdapter {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    /** OCR 引擎名称标识。 */
    public String name() {
        return "gemini-vision";
    }

    @Override
    /** 仅返回纯文本，供旧调用兼容。 */
    public String extractText(File file) throws Exception {
        return extractWithMeta(file).text;
    }

    @Override
    /** OCR 主入口：按文件类型分流图片/PDF。 */
    public OcrExtractResult extractWithMeta(File file) throws Exception {
        if (file == null || !file.exists()) throw new IllegalArgumentException("Input file not found");

        String apiKey = System.getenv("GEMINI_API_KEY");
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new RuntimeException("GEMINI_API_KEY is missing");
        }

        String ext = file.getName() == null ? "" : file.getName().toLowerCase();

        if (ext.endsWith(".pdf")) {
            List<String> all = new ArrayList<String>();
            long prompt = 0L, completion = 0L, total = 0L;
            try (PDDocument doc = PDDocument.load(file)) {
                PDFRenderer renderer = new PDFRenderer(doc);
                int pages = doc.getNumberOfPages();
                for (int i = 0; i < pages; i++) {
                    BufferedImage img = renderer.renderImageWithDPI(i, 160, ImageType.RGB);
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    ImageIO.write(img, "png", bos);
                    OcrExtractResult one = extractFromImage(apiKey, bos.toByteArray(), "image/png");
                    if (one.text != null && !one.text.trim().isEmpty()) all.add(one.text.trim());
                    prompt += nz(one.promptTokens);
                    completion += nz(one.completionTokens);
                    total += nz(one.totalTokens);
                }
            }
            OcrExtractResult out = OcrExtractResult.ofText(String.join("\n", all).trim());
            out.promptTokens = prompt;
            out.completionTokens = completion;
            out.totalTokens = total;
            return out;
        }

        return extractFromImage(apiKey, Files.readAllBytes(file.toPath()), guessMime(file.getName()));
    }

    private OcrExtractResult extractFromImage(String apiKey, byte[] bytes, String mime) throws Exception {
        String b64 = Base64.getEncoder().encodeToString(bytes);

        String instruction = "Extract invoice/GRN line items and output ONLY rows in this format: " +
                "sku|description|qty|unit_price|amount . One item per line. " +
                "If a field is unknown, use 0 for numbers and empty for text. No markdown.";

        String payload = "{" +
                "\"contents\":[{" +
                "\"parts\":[" +
                "{\"text\":\"" + escape(instruction) + "\"}," +
                "{\"inline_data\":{\"mime_type\":\"" + mime + "\",\"data\":\"" + b64 + "\"}}" +
                "]}]}";

        List<String> candidates = resolveModelCandidates(apiKey);
        Exception last = null;
        for (String model : candidates) {
            try {
                return callOnce(model, apiKey, payload);
            } catch (Exception e) {
                last = e;
                if (isModelNotFound(e)) continue;
                throw e;
            }
        }

        throw new RuntimeException("Gemini vision OCR failed: no available model from candidates " + candidates, last);
    }

    /** 单模型单次调用 Gemini 接口。 */
    private OcrExtractResult callOnce(String model, String apiKey, String payload) throws Exception {
        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" +
                model + ":generateContent?key=" + apiKey;

        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setConnectTimeout(envInt("GEMINI_CONNECT_TIMEOUT_MS", 8000));
        conn.setReadTimeout(envInt("GEMINI_READ_TIMEOUT_MS", 120000));
        conn.setDoOutput(true);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.getBytes("UTF-8"));
        }

        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        String body = readAll(is);

        if (code < 200 || code >= 300) {
            throw new RuntimeException("Gemini vision OCR failed: HTTP " + code + " (model=" + model + ") - " + body);
        }

        JsonNode root = MAPPER.readTree(body);
        OcrExtractResult result = OcrExtractResult.ofText("");
        JsonNode usage = root.path("usageMetadata");
        result.promptTokens = asLong(usage, "promptTokenCount");
        result.completionTokens = asLong(usage, "candidatesTokenCount");
        result.totalTokens = asLong(usage, "totalTokenCount");

        JsonNode candidates = root.path("candidates");
        if (candidates.isArray() && candidates.size() > 0) {
            JsonNode parts = candidates.get(0).path("content").path("parts");
            if (parts.isArray()) {
                StringBuilder sb = new StringBuilder();
                for (JsonNode p : parts) {
                    String t = p.path("text").asText("");
                    if (!t.isEmpty()) {
                        if (sb.length() > 0) sb.append('\n');
                        sb.append(t);
                    }
                }
                result.text = sb.toString().trim();
                return result;
            }
        }
        return result;
    }

    /** 解析可用模型候选集，优先已知稳定模型。 */
    private List<String> resolveModelCandidates(String apiKey) {
        Set<String> out = new LinkedHashSet<String>();

        // User configured model has highest priority.
        out.add(normalizeModelName(envOr("GEMINI_MODEL", "gemini-2.0-flash")));

        // Static fallback candidates.
        out.add("gemini-2.0-flash");
        out.add("gemini-2.0-flash-lite");
        out.add("gemini-1.5-flash-latest");
        out.add("gemini-1.5-flash");

        // Dynamic discovery from key-visible model list.
        List<String> discovered = listGenerateContentModels(apiKey);
        for (String m : discovered) {
            // keep only likely text+vision Gemini models for this OCR adapter
            if (m.startsWith("gemini-")) out.add(m);
        }

        return new ArrayList<String>(out);
    }

    private List<String> listGenerateContentModels(String apiKey) {
        try {
            String endpoint = "https://generativelanguage.googleapis.com/v1beta/models?key=" + apiKey;
            HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(envInt("GEMINI_CONNECT_TIMEOUT_MS", 8000));
            conn.setReadTimeout(envInt("GEMINI_READ_TIMEOUT_MS", 120000));

            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = readAll(is);
            if (code < 200 || code >= 300) return Collections.emptyList();

            JsonNode root = MAPPER.readTree(body);
            JsonNode arr = root.path("models");
            if (!arr.isArray()) return Collections.emptyList();

            List<String> out = new ArrayList<String>();
            for (JsonNode m : arr) {
                String name = normalizeModelName(m.path("name").asText(""));
                JsonNode methods = m.path("supportedGenerationMethods");
                boolean canGenerate = false;
                if (methods.isArray()) {
                    for (JsonNode method : methods) {
                        if ("generateContent".equals(method.asText(""))) {
                            canGenerate = true;
                            break;
                        }
                    }
                }
                if (canGenerate && !name.isEmpty()) out.add(name);
            }
            return out;
        } catch (Exception ignore) {
            return Collections.emptyList();
        }
    }

    private String normalizeModelName(String model) {
        if (model == null) return "gemini-2.0-flash";
        String m = model.trim();
        if (m.startsWith("models/")) {
            m = m.substring("models/".length());
        }
        if (m.isEmpty()) return "gemini-2.0-flash";
        return m;
    }

    private boolean isModelNotFound(Exception e) {
        String m = e == null ? "" : String.valueOf(e.getMessage());
        return m.contains("not found") || m.contains("NOT_FOUND") || m.contains("models/");
    }

    private int envInt(String key, int def) {
        String v = System.getenv(key);
        if (v == null || v.trim().isEmpty()) return def;
        try {
            return Integer.parseInt(v.trim());
        } catch (Exception ignore) {
            return def;
        }
    }

    private String envOr(String k, String def) {
        String v = System.getenv(k);
        return (v == null || v.trim().isEmpty()) ? def : v.trim();
    }

    private String guessMime(String n) {
        String x = (n == null ? "" : n.toLowerCase());
        if (x.endsWith(".png")) return "image/png";
        if (x.endsWith(".jpg") || x.endsWith(".jpeg")) return "image/jpeg";
        if (x.endsWith(".webp")) return "image/webp";
        return "image/png";
    }

    private String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    private long nz(Long v) { return v == null ? 0L : v.longValue(); }

    private Long asLong(JsonNode node, String key) {
        JsonNode v = node == null ? null : node.path(key);
        if (v == null || v.isMissingNode() || v.isNull()) return null;
        if (v.isNumber()) return v.asLong();
        try { return Long.parseLong(v.asText("0")); } catch (Exception e) { return null; }
    }

    private String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), "UTF-8");
    }
}
