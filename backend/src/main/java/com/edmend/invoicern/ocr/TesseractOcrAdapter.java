package com.edmend.invoicern.ocr;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class TesseractOcrAdapter implements OcrAdapter {
    @Override
    /** OCR 引擎名称标识。 */
    public String name() {
        return "tesseract";
    }

    @Override
    /** Tesseract 主入口：图片直接跑，PDF 先分页渲染。 */
    public String extractText(File file) throws Exception {
        String n = file.getName().toLowerCase();
        if (n.endsWith(".pdf")) {
            return extractPdf(file);
        }
        return runTesseract(file);
    }

    /** PDF 逐页渲染为图片并串联识别结果。 */
    private String extractPdf(File pdf) throws Exception {
        StringBuilder sb = new StringBuilder();
        File tempDir = new File(System.getProperty("java.io.tmpdir"), "ocr-pdf-" + System.nanoTime());
        if (!tempDir.mkdirs()) {
            throw new RuntimeException("failed to create temp dir for pdf OCR");
        }

        try (PDDocument doc = PDDocument.load(pdf)) {
            PDFRenderer renderer = new PDFRenderer(doc);
            int pages = doc.getNumberOfPages();
            for (int i = 0; i < pages; i++) {
                BufferedImage img = renderer.renderImageWithDPI(i, 200, ImageType.RGB);
                File pageImg = new File(tempDir, "page-" + (i + 1) + ".png");
                ImageIO.write(img, "png", pageImg);

                if (i > 0) sb.append("\n\n");
                sb.append("# page ").append(i + 1).append("\n");
                sb.append(runTesseract(pageImg));
            }
        } finally {
            File[] files = tempDir.listFiles();
            if (files != null) {
                for (File f : files) f.delete();
            }
            tempDir.delete();
        }

        return sb.toString();
    }

    /** 调用本机 tesseract 命令并读取输出。 */
    private String runTesseract(File file) throws Exception {
        Process p = new ProcessBuilder("tesseract", file.getAbsolutePath(), "stdout", "-l", "eng")
                .redirectErrorStream(true)
                .start();
        try (InputStream is = p.getInputStream()) {
            String out = readAll(is);
            int code = p.waitFor();
            if (code != 0) throw new RuntimeException("tesseract failed: " + out);
            return out;
        }
    }

    private String readAll(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) != -1) {
            bos.write(buf, 0, n);
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }
}
