package com.edmend.invoicern.ocr;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Qwen vision OCR adapter (DashScope OpenAI-compatible chat/completions API).
 *
 * Reliability notes:
 * 1) Supports endpoint fallback with sticky-success endpoint.
 * 2) Supports configurable connect/read timeout.
 * 3) Resizes large images to reduce request body and waiting time.
 */
public class QwenVisionOcrAdapter implements OcrAdapter {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static volatile String LAST_GOOD_ENDPOINT = null;

    @Override
    /** OCR 引擎名称标识。 */
    public String name() {
        return "qwen-vision";
    }

    @Override
    /** 仅返回纯文本，供旧调用方兼容。 */
    public String extractText(File file) throws Exception {
        return extractWithMeta(file).text;
    }

    @Override
    /**
     * OCR 主入口：支持图片与 PDF。
     * PDF 会逐页渲染后调用 extractFromImage，并聚合 token。
     */
    public OcrExtractResult extractWithMeta(File file) throws Exception {
        if (file == null || !file.exists()) throw new IllegalArgumentException("Input file not found");

        String apiKey = System.getenv("DASHSCOPE_API_KEY");
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new RuntimeException("DASHSCOPE_API_KEY is missing");
        }

        String model = envOr("QWEN_MODEL", "qwen-vl-plus-latest");
        String ext = file.getName() == null ? "" : file.getName().toLowerCase();

        if (ext.endsWith(".pdf")) {
            List<String> all = new ArrayList<String>();
            long prompt = 0L, completion = 0L, total = 0L;
            int dpi = envInt("QWEN_PDF_DPI", 144);
            try (PDDocument doc = PDDocument.load(file)) {
                PDFRenderer renderer = new PDFRenderer(doc);
                int pages = doc.getNumberOfPages();
                for (int i = 0; i < pages; i++) {
                    BufferedImage img = renderer.renderImageWithDPI(i, dpi, ImageType.RGB);
                    byte[] png = toPngBytes(img);
                    byte[] optimized = downscaleIfNeeded(png, envInt("QWEN_MAX_IMAGE_SIDE", 1600));
                    OcrExtractResult one = extractFromImage(model, apiKey, optimized, "image/png");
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

        byte[] raw = Files.readAllBytes(file.toPath());
        byte[] optimized = downscaleIfNeeded(raw, envInt("QWEN_MAX_IMAGE_SIDE", 1600));
        return extractFromImage(model, apiKey, optimized, guessMime(file.getName()));
    }

    /**
     * 单图提取入口：构造 OpenAI-compatible payload，轮询候选 endpoint，
     * 一旦某 endpoint 成功会写入 LAST_GOOD_ENDPOINT 作为后续优先地址。
     */
    private OcrExtractResult extractFromImage(String model, String apiKey, byte[] bytes, String mime) throws Exception {
        String b64 = Base64.getEncoder().encodeToString(bytes);
        String dataUrl = "data:" + mime + ";base64," + b64;

        String instruction = "Read the invoice image and output plain text only (no markdown), in 2 sections:\n" +
                "[HEADER]\n" +
                "Include key lines exactly as text when present: Supplier, ABN, Invoice Number, Invoice Date, Due Date, PO Number, Order Number, Sold To, Deliver To, Phone, Payment Terms, Delivery Date, Docket Number, totals.\n" +
                "[LINE_ITEMS]\n" +
                "Output normalized rows as: sku|description|qty|unit_price|amount|gst_rate|gst_amount . One item per line. " +
                "If unknown, use 0 for numbers and empty for text.";

        String payload = "{" +
                "\"model\":\"" + escape(model) + "\"," +
                "\"messages\":[{" +
                "\"role\":\"user\"," +
                "\"content\":[" +
                "{\"type\":\"text\",\"text\":\"" + escape(instruction) + "\"}," +
                "{\"type\":\"image_url\",\"image_url\":{\"url\":\"" + dataUrl + "\"}}" +
                "]}]" +
                "}";

        List<String> urls = resolveQwenUrls();
        Exception last = null;
        for (String url : urls) {
            try {
                OcrExtractResult out = callOnce(url, apiKey, payload);
                LAST_GOOD_ENDPOINT = url;
                return out;
            } catch (Exception e) {
                last = e;
                if (isConnectTimeout(e)) continue;
                throw e;
            }
        }

        throw new RuntimeException("Qwen vision OCR failed on all endpoints: " + urls, last);
    }

    /** 单次 HTTP 调用 DashScope 接口，解析文本与 usage。 */
    private OcrExtractResult callOnce(String endpoint, String apiKey, String payload) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Authorization", "Bearer " + apiKey);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setConnectTimeout(envInt("QWEN_CONNECT_TIMEOUT_MS", 5000));
        conn.setReadTimeout(envInt("QWEN_READ_TIMEOUT_MS", 60000));
        conn.setDoOutput(true);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.getBytes("UTF-8"));
        }

        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        String body = readAll(is);

        if (code < 200 || code >= 300) {
            throw new RuntimeException("Qwen vision OCR failed: HTTP " + code + " @" + endpoint + " - " + body);
        }

        JsonNode root = MAPPER.readTree(body);
        OcrExtractResult result = OcrExtractResult.ofText("");
        JsonNode usage = root.path("usage");
        result.promptTokens = asLong(usage, "prompt_tokens");
        result.completionTokens = asLong(usage, "completion_tokens");
        result.totalTokens = asLong(usage, "total_tokens");

        JsonNode choices = root.path("choices");
        if (choices.isArray() && choices.size() > 0) {
            String text = choices.get(0).path("message").path("content").asText("").trim();
            result.text = text;
            return result;
        }
        return result;
    }

    /**
     * 生成待尝试的 endpoint 列表：
     * 1) 上次成功地址优先
     * 2) 主/备官方地址兜底
     */
    private List<String> resolveQwenUrls() {
        String custom = System.getenv("QWEN_BASE_URL");
        List<String> out = new ArrayList<String>();

        if (custom != null && !custom.trim().isEmpty()) {
            String[] parts = custom.split(",");
            for (String p : parts) {
                String u = p == null ? "" : p.trim();
                if (!u.isEmpty()) out.add(u);
            }
        } else {
            // Default to INTL first, then CN.
            out.add("https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions");
            out.add("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions");
        }

        if (LAST_GOOD_ENDPOINT != null && out.remove(LAST_GOOD_ENDPOINT)) {
            out.add(0, LAST_GOOD_ENDPOINT);
        }
        return out;
    }

    /**
     * 图像降采样：限制最长边，降低请求体大小与超时概率。
     */
    private byte[] downscaleIfNeeded(byte[] bytes, int maxSide) {
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(bytes));
            if (src == null) return bytes;
            int w = src.getWidth();
            int h = src.getHeight();
            int bigger = Math.max(w, h);
            if (bigger <= maxSide || maxSide <= 0) return bytes;

            double ratio = (double) maxSide / (double) bigger;
            int nw = Math.max(1, (int) Math.round(w * ratio));
            int nh = Math.max(1, (int) Math.round(h * ratio));
            BufferedImage dst = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = dst.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src, 0, 0, nw, nh, null);
            g.dispose();

            return toPngBytes(dst);
        } catch (Exception ignore) {
            return bytes;
        }
    }

    /** BufferedImage 转 PNG 字节数组。 */
    private byte[] toPngBytes(BufferedImage image) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bos);
        return bos.toByteArray();
    }

    /** 判断是否连接超时（用于 endpoint 轮询重试）。 */
    private boolean isConnectTimeout(Throwable t) {
        Throwable cur = t;
        while (cur != null) {
            if (cur instanceof ConnectException || cur instanceof SocketTimeoutException) return true;
            cur = cur.getCause();
        }
        return false;
    }

    /** 读取整型环境变量，失败回退默认值。 */
    private int envInt(String key, int def) {
        String v = System.getenv(key);
        if (v == null || v.trim().isEmpty()) return def;
        try {
            return Integer.parseInt(v.trim());
        } catch (Exception ignore) {
            return def;
        }
    }

    /** 读取字符串环境变量，空值回退默认值。 */
    private String envOr(String k, String def) {
        String v = System.getenv(k);
        return (v == null || v.trim().isEmpty()) ? def : v.trim();
    }

    /** 根据文件名推断 mime。 */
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

    /** 从 JSON 节点安全读取 Long。 */
    private Long asLong(JsonNode node, String key) {
        JsonNode v = node == null ? null : node.path(key);
        if (v == null || v.isMissingNode() || v.isNull()) return null;
        if (v.isNumber()) return v.asLong();
        try { return Long.parseLong(v.asText("0")); } catch (Exception e) { return null; }
    }

    /** 读取输入流为 UTF-8 字符串。 */
    private String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), "UTF-8");
    }
}
