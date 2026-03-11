package com.edmend.invoicern.manager;

import com.edmend.invoicern.ocr.IOcrResolver;
import com.edmend.invoicern.ocr.OcrAdapter;
import com.edmend.invoicern.ocr.OcrExtractResult;
import com.edmend.invoicern.service.CompareService;
import com.edmend.invoicern.service.ExpectedPersistenceService;
import com.edmend.invoicern.service.FeedbackPersistenceService;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

/**
 * invoice-only 复核流程管理器。
 *
 * 负责样本目录浏览、期望结果读写、Qwen 运行与人工反馈落盘。
 */
@Component
public class InvoiceOnlyManager implements IInvoiceOnlyManager {
    private static final Path ORIGINAL_EXPORTS_DIR = Paths.get("exports", "original");
    private static final String DEFAULT_SAMPLE_FOLDER = "invoice_only";
    private static final Path EXPECTED_EXPORTS_DIR = Paths.get("exports", "expected");
    private static final Path FEEDBACK_EXPORTS_DIR = Paths.get("exports", "feedback");

    private final CompareService compareService;
    private final IOcrResolver ocrResolver;
    private final FeedbackPersistenceService feedbackPersistenceService;
    private final ExpectedPersistenceService expectedPersistenceService;

    public InvoiceOnlyManager(
            CompareService compareService,
            IOcrResolver ocrResolver,
            FeedbackPersistenceService feedbackPersistenceService,
            ExpectedPersistenceService expectedPersistenceService
    ) {
        this.compareService = compareService;
        this.ocrResolver = ocrResolver;
        this.feedbackPersistenceService = feedbackPersistenceService;
        this.expectedPersistenceService = expectedPersistenceService;
    }

    /**
     * 列出 invoice-only 可选样本目录。
     */
    public Map<String, Object> listFolders() throws Exception {
        List<String> folders = new ArrayList<String>();
        Path root = ORIGINAL_EXPORTS_DIR.toAbsolutePath().normalize();
        if (Files.exists(root)) {
            Files.list(root).filter(Files::isDirectory).forEach(p -> folders.add(p.getFileName().toString()));
        }
        Collections.sort(folders);
        if (!folders.contains(DEFAULT_SAMPLE_FOLDER)) folders.add(0, DEFAULT_SAMPLE_FOLDER);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("folders", folders);
        out.put("defaultFolder", DEFAULT_SAMPLE_FOLDER);
        out.put("rootDir", root.toString());
        return out;
    }

    /**
     * 列出指定目录下可复核样本（图片/PDF），并返回是否已有 expected。
     */
    public Map<String, Object> listSamples(String folder) throws Exception {
        List<Map<String, Object>> samples = new ArrayList<Map<String, Object>>();
        Path base = resolveOriginalFolder(folder);
        if (!Files.exists(base)) {
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("folder", folder);
            out.put("samples", samples);
            out.put("baseDir", base.toString());
            return out;
        }

        List<Path> files = new ArrayList<Path>();
        Files.list(base)
                .filter(Files::isRegularFile)
                .filter(p -> {
                    String n = p.getFileName().toString().toLowerCase();
                    return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp") || n.endsWith(".pdf");
                })
                .forEach(files::add);

        files.sort(Comparator.comparing(p -> p.getFileName().toString()));
        for (Path p : files) {
            String fn = p.getFileName().toString();
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("filename", fn);
            row.put("sizeBytes", Files.size(p));
            row.put("imageUrl", "/api/invoice-only/image/" + fn + "?folder=" + folder);
            row.put("hasExpected", Files.exists(expectedPathFor(folder, fn)));
            samples.add(row);
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("folder", folder);
        out.put("samples", samples);
        out.put("baseDir", base.toString());
        return out;
    }

    /**
     * 解析并校验样本文件路径，防止目录穿越。
     */
    public Path resolveSampleFile(String folder, String filename) throws Exception {
        Path base = resolveOriginalFolder(folder);
        Path p = base.resolve(filename).normalize();
        if (!p.startsWith(base) || !Files.exists(p) || !Files.isRegularFile(p)) {
            throw new IllegalArgumentException("file not found: " + filename);
        }
        return p;
    }

    /**
     * 读取样本对应 expected 内容（不存在则返回空字符串）。
     */
    public Map<String, Object> getExpected(String folder, String filename) throws Exception {
        String safeFolder = sanitizeFolder(folder);
        String expected = expectedPersistenceService.getExpected(safeFolder, filename);
        boolean existsInDb = expected != null && !expected.trim().isEmpty();

        // 兼容兜底：若 DB 未命中，仍尝试读取历史文件
        if (!existsInDb) {
            Path p = expectedPathFor(safeFolder, filename);
            if (Files.exists(p)) expected = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("filename", filename);
        out.put("exists", expected != null && !expected.isEmpty());
        out.put("expected", expected == null ? "" : expected);
        return out;
    }

    /**
     * 保存样本 expected 内容到 exports/expected。
     */
    public Map<String, Object> saveExpected(String folder, String filename, String expected) throws Exception {
        String safeFolder = sanitizeFolder(folder);
        String content = String.valueOf(expected == null ? "{}" : expected).trim();

        // 1) 主写：MySQL
        expectedPersistenceService.saveExpected(safeFolder, filename, content);

        // 2) 兼容写：文件
        Path p = expectedPathFor(safeFolder, filename);
        Files.createDirectories(p.getParent());
        Files.write(p, content.getBytes(StandardCharsets.UTF_8));

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("filename", filename);
        out.put("savedTo", p.toAbsolutePath().toString());
        out.put("savedToDb", true);
        return out;
    }

    /**
     * 对单样本执行 qwen-vision OCR，并返回抽取结果。
     */
    public Map<String, Object> runQwen(String folder, String filename) throws Exception {
        Path p = resolveSampleFile(folder, filename);
        OcrAdapter adapter = ocrResolver.resolve("qwen-vision");

        long t0 = System.currentTimeMillis();
        OcrExtractResult ocr = adapter.extractWithMeta(p.toFile());
        long totalMs = System.currentTimeMillis() - t0;

        String rawText = ocr == null ? "" : String.valueOf(ocr.text == null ? "" : ocr.text);
        Map<String, Object> extracted = compareService.extractFields(rawText, "invoice");

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("filename", filename);
        out.put("folder", folder);
        out.put("ocrEngine", adapter.name());
        out.put("rawText", rawText);
        out.put("extracted", extracted);
        out.put("promptTokens", nz(ocr == null ? null : ocr.promptTokens));
        out.put("completionTokens", nz(ocr == null ? null : ocr.completionTokens));
        out.put("totalTokens", nz(ocr == null ? null : ocr.totalTokens));
        out.put("totalMs", totalMs);
        return out;
    }

    /**
     * 保存人工反馈（good/fair/poor），用于后续质量回顾。
     */
    public Map<String, Object> saveFeedback(String folder, String filename, String rating, String comment, Object totalMs, Object totalTokens) throws Exception {
        String normalizedRating = normalizeFeedbackRating(rating);
        if (normalizedRating.isEmpty()) {
            throw new IllegalArgumentException("rating must be one of: good, fair, poor");
        }

        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("timestamp", System.currentTimeMillis());
        row.put("folder", sanitizeFolder(folder));
        row.put("filename", filename);
        row.put("rating", normalizedRating);
        row.put("comment", String.valueOf(comment == null ? "" : comment).trim());
        row.put("totalMs", totalMs);
        row.put("totalTokens", totalTokens);
        row.put("ocrEngine", "qwen-vision");

        // 1) 主写：MySQL
        feedbackPersistenceService.save(
                sanitizeFolder(folder),
                filename,
                normalizedRating,
                String.valueOf(comment == null ? "" : comment).trim(),
                toLong(totalMs),
                toLong(totalTokens),
                "qwen-vision"
        );

        // 2) 兼容写：JSONL（便于历史脚本继续可用，可后续下线）
        Path dir = FEEDBACK_EXPORTS_DIR.toAbsolutePath().normalize();
        Files.createDirectories(dir);
        Path p = dir.resolve("invoice_only_feedback.jsonl");
        String line = toJsonLine(row) + "\n";
        Files.write(p, line.getBytes(StandardCharsets.UTF_8), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("savedTo", p.toString());
        out.put("savedToDb", true);
        out.put("rating", normalizedRating);
        return out;
    }

    private long nz(Long v) {
        return v == null ? 0L : v.longValue();
    }

    private Long toLong(Object v) {
        if (v == null) return null;
        if (v instanceof Number) return ((Number) v).longValue();
        try {
            return Long.parseLong(String.valueOf(v).trim());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 将 folder 解析为 original 根目录下安全路径。
     */
    private Path resolveOriginalFolder(String folder) {
        String safeFolder = sanitizeFolder(folder);
        Path root = ORIGINAL_EXPORTS_DIR.toAbsolutePath().normalize();
        Path p = root.resolve(safeFolder).normalize();
        if (!p.startsWith(root)) {
            throw new IllegalArgumentException("invalid folder: " + folder);
        }
        return p;
    }

    private Path expectedPathFor(String folder, String filename) {
        String safeFolder = sanitizeFolder(folder);
        String jsonName = filename + ".expected.json";
        return EXPECTED_EXPORTS_DIR.toAbsolutePath().normalize().resolve(safeFolder).resolve(jsonName);
    }

    private String sanitizeFolder(String folder) {
        String f = (folder == null || folder.trim().isEmpty()) ? DEFAULT_SAMPLE_FOLDER : folder.trim();
        if (!f.matches("[a-zA-Z0-9._-]+")) {
            throw new IllegalArgumentException("invalid folder: " + folder);
        }
        return f;
    }

    private String normalizeFeedbackRating(String raw) {
        String r = raw == null ? "" : raw.trim().toLowerCase();
        if (r.isEmpty()) return "";
        if (r.equals("good") || r.equals("正确")) return "good";
        if (r.equals("fair") || r.equals("略差")) return "fair";
        if (r.equals("poor") || r.equals("很差")) return "poor";
        return "";
    }

    /**
     * 轻量 JSONL 序列化（避免引入额外依赖，仅用于反馈日志）。
     */
    private String toJsonLine(Map<String, Object> m) {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : m.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(escapeJson(e.getKey())).append('"').append(':');
            Object v = e.getValue();
            if (v == null) {
                sb.append("null");
            } else if (v instanceof Number || v instanceof Boolean) {
                sb.append(String.valueOf(v));
            } else {
                sb.append('"').append(escapeJson(String.valueOf(v))).append('"');
            }
        }
        sb.append("}");
        return sb.toString();
    }

    private String escapeJson(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }
}
