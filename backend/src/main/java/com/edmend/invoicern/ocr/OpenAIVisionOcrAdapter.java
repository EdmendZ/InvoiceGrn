package com.edmend.invoicern.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * OpenAI Vision OCR 适配器。
 *
 * 能力：
 * - 支持图片和 PDF（PDF 按页渲染后逐页提取）
 * - 返回文本 + token 统计，供成本评估
 */
public class OpenAIVisionOcrAdapter implements OcrAdapter {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    /** OCR 引擎名称标识。 */
    public String name() {
        return "openai-vision";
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

        String apiKey = System.getenv("OPENAI_API_KEY");
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new RuntimeException("OPENAI_API_KEY is missing");
        }

        String model = envOr("OPENAI_MODEL", "gpt-4o-mini");
        String ext = file.getName() == null ? "" : file.getName().toLowerCase();

        if (ext.endsWith(".pdf")) {
            return extractFromPdf(model, apiKey, file);
        }

        return extractFromImageBytes(model, apiKey, Files.readAllBytes(file.toPath()), guessMime(file.getName()));
    }

    /** PDF 逐页渲染并聚合识别结果。 */
    private OcrExtractResult extractFromPdf(String model, String apiKey, File pdf) throws Exception {
        List<String> all = new ArrayList<String>();
        long prompt = 0L, completion = 0L, total = 0L;
        try (PDDocument doc = PDDocument.load(pdf)) {
            PDFRenderer renderer = new PDFRenderer(doc);
            int pages = doc.getNumberOfPages();
            for (int i = 0; i < pages; i++) {
                BufferedImage img = renderer.renderImageWithDPI(i, 200, ImageType.RGB);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                ImageIO.write(img, "png", bos);
                OcrExtractResult one = extractFromImageBytes(model, apiKey, bos.toByteArray(), "image/png");
                String text = one == null ? "" : one.text;
                if (text != null && !text.trim().isEmpty()) all.add(text.trim());
                if (one != null) {
                    prompt += nz(one.promptTokens);
                    completion += nz(one.completionTokens);
                    total += nz(one.totalTokens);
                }
            }
        }
        OcrExtractResult out = OcrExtractResult.ofText(String.join("\n", all).trim());
        out.promptTokens = prompt;
        out.completionTokens = completion;
        out.totalTokens = total;
        return out;
    }

    /** 图片字节提取：调用 OpenAI chat/completions。 */
    private OcrExtractResult extractFromImageBytes(String model, String apiKey, byte[] bytes, String mime) throws Exception {
        String b64 = Base64.getEncoder().encodeToString(bytes);
        String dataUrl = "data:" + mime + ";base64," + b64;

        String instruction = "Extract invoice/GRN line items and output ONLY rows in this format: " +
                "sku|description|qty|unit_price|amount . One item per line. " +
                "If a field is unknown, use 0 for numbers and empty for text. No markdown.";

        String payload = "{" +
                "\"model\":\"" + escape(model) + "\"," +
                "\"input\":[{" +
                "\"role\":\"user\"," +
                "\"content\":[" +
                "{\"type\":\"input_text\",\"text\":\"" + escape(instruction) + "\"}," +
                "{\"type\":\"input_image\",\"image_url\":\"" + dataUrl + "\"}" +
                "]}]" +
                "}";

        HttpURLConnection conn = (HttpURLConnection) new URL("https://api.openai.com/v1/responses").openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Authorization", "Bearer " + apiKey);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.getBytes("UTF-8"));
        }

        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        String body = readAll(is);

        if (code < 200 || code >= 300) {
            throw new RuntimeException("OpenAI vision OCR failed: HTTP " + code + " - " + body);
        }

        JsonNode root = MAPPER.readTree(body);
        OcrExtractResult result = OcrExtractResult.ofText("");
        JsonNode usage = root.path("usage");
        result.promptTokens = asLong(usage, "input_tokens");
        result.completionTokens = asLong(usage, "output_tokens");
        result.totalTokens = asLong(usage, "total_tokens");

        String out = root.path("output_text").asText("").trim();
        if (!out.isEmpty()) {
            result.text = out;
            return result;
        }

        JsonNode output = root.path("output");
        if (output.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode o : output) {
                JsonNode content = o.path("content");
                if (!content.isArray()) continue;
                for (JsonNode c : content) {
                    if ("output_text".equals(c.path("type").asText())) {
                        String t = c.path("text").asText("");
                        if (!t.isEmpty()) {
                            if (sb.length() > 0) sb.append('\n');
                            sb.append(t);
                        }
                    }
                }
            }
            result.text = sb.toString().trim();
            return result;
        }
        return result;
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
        if (x.endsWith(".pdf")) return "application/pdf";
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
