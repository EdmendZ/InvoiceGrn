package com.edmend.invoicern.ocr;

import com.amazonaws.auth.AWSCredentialsProvider;
import com.amazonaws.auth.AWSStaticCredentialsProvider;
import com.amazonaws.auth.BasicAWSCredentials;
import com.amazonaws.auth.DefaultAWSCredentialsProviderChain;
import com.amazonaws.services.textract.AmazonTextract;
import com.amazonaws.services.textract.AmazonTextractClientBuilder;
import com.amazonaws.services.textract.model.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * AWS Textract OCR 适配器。
 *
 * 说明：
 * - PDF 优先走 AnalyzeExpense/AnalyzeDocument 的结构化结果。
 * - 图片走 DetectDocumentText。
 * - 输出会被规整为后续对账可解析的文本行。
 */
public class TextractOcrAdapter implements OcrAdapter {
    @Override
    /** OCR 引擎名称标识。 */
    public String name() {
        return "textract";
    }

    @Override
    /** Textract 主入口：图片与 PDF 分流。 */
    public String extractText(File file) throws Exception {
        if (file == null || !file.exists()) {
            throw new IllegalArgumentException("Input file not found");
        }

        String region = getenvOrDefault("AWS_REGION", "us-west-1");
        AmazonTextract client = AmazonTextractClientBuilder.standard()
                .withRegion(region)
                .withCredentials(resolveCredentials())
                .build();

        try {
            String ext = extension(file.getName());
            if ("pdf".equals(ext)) {
                return extractFromPdf(client, file);
            }

            byte[] bytes = Files.readAllBytes(file.toPath());
            String expenseMapped = extractExpenseAsPipe(client, bytes);
            if (notBlank(expenseMapped)) return expenseMapped;

            return detectText(client, bytes);
        } catch (Exception e) {
            throw new RuntimeException("Textract OCR failed: " + e.getMessage() + ". Region=" + region + ".", e);
        } finally {
            try { client.shutdown(); } catch (Exception ignore) {}
        }
    }

    /** PDF 逐页渲染后，优先尝试费用字段抽取。 */
    private String extractFromPdf(AmazonTextract client, File pdfFile) throws Exception {
        List<String> allRows = new ArrayList<String>();
        List<String> fallbackText = new ArrayList<String>();

        try (PDDocument pd = PDDocument.load(pdfFile)) {
            PDFRenderer renderer = new PDFRenderer(pd);
            int pages = pd.getNumberOfPages();
            for (int i = 0; i < pages; i++) {
                BufferedImage img = renderer.renderImageWithDPI(i, 200, ImageType.RGB);
                byte[] bytes = toPngBytes(img);

                String rows = extractExpenseAsPipe(client, bytes);
                if (notBlank(rows)) {
                    for (String line : rows.split("\\R")) {
                        String x = line.trim();
                        if (!x.isEmpty()) allRows.add(x);
                    }
                } else {
                    String plain = detectText(client, bytes);
                    if (notBlank(plain)) {
                        fallbackText.add("# page " + (i + 1));
                        fallbackText.add(plain);
                    }
                }
            }
        }

        if (!allRows.isEmpty()) return joinLines(allRows);
        return joinLines(fallbackText);
    }

    private byte[] toPngBytes(BufferedImage img) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", bos);
        return bos.toByteArray();
    }

    /** 文本检测兜底接口（行文本返回）。 */
    private String detectText(AmazonTextract client, byte[] bytes) {
        DetectDocumentTextRequest req = new DetectDocumentTextRequest()
                .withDocument(new Document().withBytes(ByteBuffer.wrap(bytes)));
        DetectDocumentTextResult res = client.detectDocumentText(req);
        List<String> lines = new ArrayList<String>();
        if (res.getBlocks() != null) {
            for (Block b : res.getBlocks()) {
                if ("LINE".equals(b.getBlockType()) && b.getText() != null) {
                    lines.add(b.getText());
                }
            }
        }
        return joinLines(lines);
    }

    /** 费用字段抽取并规整为 pipe 行格式。 */
    private String extractExpenseAsPipe(AmazonTextract client, byte[] bytes) {
        AnalyzeExpenseRequest req = new AnalyzeExpenseRequest()
                .withDocument(new Document().withBytes(ByteBuffer.wrap(bytes)));
        AnalyzeExpenseResult res = client.analyzeExpense(req);
        if (res.getExpenseDocuments() == null || res.getExpenseDocuments().isEmpty()) {
            return "";
        }

        List<String> rows = new ArrayList<String>();
        for (ExpenseDocument doc : res.getExpenseDocuments()) {
            if (doc.getLineItemGroups() == null) continue;
            for (LineItemGroup g : doc.getLineItemGroups()) {
                if (g.getLineItems() == null) continue;
                for (LineItemFields li : g.getLineItems()) {
                    String sku = "";
                    String desc = "";
                    String qty = "0";
                    String unitPrice = "0";
                    String amount = "0";

                    if (li.getLineItemExpenseFields() != null) {
                        for (ExpenseField f : li.getLineItemExpenseFields()) {
                            String type = fieldType(f.getType());
                            String val = fieldValue(f.getValueDetection());
                            if (!notBlank(type)) continue;

                            if ("ITEM".equals(type)) desc = val;
                            else if ("QUANTITY".equals(type)) qty = cleanNum(val);
                            else if ("PRICE".equals(type) || "UNIT_PRICE".equals(type)) unitPrice = cleanNum(val);
                            else if ("PRODUCT_CODE".equals(type) || "SKU".equals(type)) sku = val;
                            else if ("EXPENSE_ROW".equals(type) || "AMOUNT".equals(type)) amount = cleanNum(val);
                        }
                    }

                    if (!notBlank(amount)) {
                        try { amount = String.valueOf(Double.parseDouble(qty) * Double.parseDouble(unitPrice)); }
                        catch (Exception ignore) { amount = "0"; }
                    }

                    if (notBlank(desc) || notBlank(sku)) {
                        rows.add(safe(sku) + "|" + safe(desc) + "|" + safe(qty) + "|" + safe(unitPrice) + "|" + safe(amount));
                    }
                }
            }
        }
        return joinLines(rows);
    }

    /** 解析 AWS 凭据来源（默认链路）。 */
    private AWSCredentialsProvider resolveCredentials() {
        String ak = System.getenv("AWS_ACCESS_KEY_ID");
        String sk = System.getenv("AWS_SECRET_ACCESS_KEY");
        if (notBlank(ak) && notBlank(sk)) {
            return new AWSStaticCredentialsProvider(new BasicAWSCredentials(ak.trim(), sk.trim()));
        }
        return DefaultAWSCredentialsProviderChain.getInstance();
    }

    private String fieldType(ExpenseType t) {
        if (t == null) return "";
        return t.getText() == null ? "" : t.getText().trim().toUpperCase();
    }

    private String fieldValue(ExpenseDetection d) {
        if (d == null || d.getText() == null) return "";
        return d.getText().trim();
    }

    private String cleanNum(String s) {
        if (!notBlank(s)) return "0";
        String x = s.replaceAll("[^0-9.\\-]", "");
        return notBlank(x) ? x : "0";
    }

    private String safe(String s) {
        if (s == null) return "";
        return s.replace('|', ' ').trim();
    }

    private String getenvOrDefault(String k, String def) {
        String v = System.getenv(k);
        return notBlank(v) ? v.trim() : def;
    }

    private boolean notBlank(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private String extension(String n) {
        if (n == null) return "";
        int i = n.lastIndexOf('.');
        return i >= 0 ? n.substring(i + 1).toLowerCase() : "";
    }

    private String joinLines(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }
}
