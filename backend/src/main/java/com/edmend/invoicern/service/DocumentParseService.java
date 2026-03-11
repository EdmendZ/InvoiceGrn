package com.edmend.invoicern.service;

import com.edmend.invoicern.model.LineItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 文档解析服务。
 *
 * 负责将 OCR 原始文本解析为行项目（LineItem），按多种策略降级解析：
 * 1) 管道格式（sku|desc|qty|price|amount）
 * 2) 发票自然文本行
 * 3) GRN 表格文本
 * 4) GRN 宽松模式（仅 code + description）
 */
public class DocumentParseService {

    /**
     * 通用解析入口：自动尝试多种解析策略，直到得到有效结果。
     */
    public List<LineItem> parse(String text) {
        List<LineItem> out = new ArrayList<LineItem>();
        String[] lines = Optional.ofNullable(text).orElse("").split("\\R");

        List<String> merged = new ArrayList<String>();
        for (String raw : lines) {
            String row = raw == null ? "" : raw.trim();
            if (row.isEmpty() || row.startsWith("#")) continue;

            String[] p = row.split("\\|", -1);

            // OCR 常见断行：上一行是 sku|desc，下一行是 -|qty|price|amount
            // 这里先做拼接再解析，降低碎行导致的漏识别。
            boolean isDashContinuation = p.length >= 4 && ("-".equals(p[0].trim()) || p[0].trim().isEmpty());
            if (isDashContinuation && !merged.isEmpty()) {
                String prev = merged.remove(merged.size() - 1);
                String tail = joinWithPipe(p, 1);
                merged.add(prev + "|" + tail);
                continue;
            }

            if (!merged.isEmpty()) {
                String prev = merged.get(merged.size() - 1);
                String[] prevParts = prev.split("\\|", -1);
                if (prevParts.length == 2 && p.length >= 4) {
                    String sku = prevParts[0].trim();
                    String desc = (prevParts[1] + " " + p[0]).trim();
                    String qty = p[1].trim();
                    String unit = p[2].trim();
                    String amount = p[3].trim();
                    String mergedRow = sku + "|" + desc + "|" + qty + "|" + unit + "|" + amount;
                    merged.set(merged.size() - 1, mergedRow);
                    continue;
                }
            }

            merged.add(row);
        }

        int idx = 1;
        for (String row : merged) {
            String[] p = row.split("\\|", -1);
            if (p.length < 5) continue;

            LineItem li = new LineItem();
            li.lineId = String.valueOf(idx++);
            li.sku = p[0].trim();
            li.description = p[1].trim();
            li.qty = parseDouble(p[2]);
            li.unitPrice = parseDouble(p[3]);
            li.amount = parseDouble(p[4]);
            if (p.length >= 6) li.gstRate = parseDouble(p[5]);
            if (p.length >= 7) li.gstAmount = parseDouble(p[6]);

            if (li.amount <= 0 && li.qty > 0 && li.unitPrice > 0) {
                li.amount = li.qty * li.unitPrice;
            }
            out.add(li);
        }

        if (out.isEmpty()) {
            out = parseInvoicePlainText(lines);
        }
        if (out.isEmpty()) {
            out = parseGrnPlainText(lines);
        }
        if (out.isEmpty()) {
            out = parseGrnLoose(lines);
        }

        return out;
    }

    /**
     * 按单据类型优先解析：invoice 优先发票规则，grn/rn 优先 GRN 规则。
     */
    public List<LineItem> parseForDocType(String text, String docType) {
        String[] rawLines = Optional.ofNullable(text).orElse("").split("\\R");
        String t = normalizeDocType(docType);

        if ("invoice".equals(t)) {
            List<LineItem> x = parseInvoicePlainText(rawLines);
            if (!x.isEmpty()) return x;
            return parse(text);
        }

        if ("grn".equals(t) || "rn".equals(t)) {
            List<LineItem> x = parseGrnPlainText(rawLines);
            if (!x.isEmpty()) return x;
            x = parseGrnLoose(rawLines);
            if (!x.isEmpty()) return x;
            return parse(text);
        }

        return parse(text);
    }

    /**
     * 规范化 docType：仅保留 invoice / grn（rn 归并为 grn）。
     */
    public String normalizeDocType(String docType) {
        String t = docType == null ? "invoice" : docType.trim().toLowerCase();
        if ("rn".equals(t)) return "grn";
        if (!"invoice".equals(t) && !"grn".equals(t)) return "invoice";
        return t;
    }

    /** 把数组指定起点后的元素按 | 重新拼接。 */
    private String joinWithPipe(String[] arr, int startInclusive) {
        StringBuilder sb = new StringBuilder();
        for (int i = startInclusive; i < arr.length; i++) {
            if (i > startInclusive) sb.append('|');
            sb.append(arr[i] == null ? "" : arr[i].trim());
        }
        return sb.toString();
    }

    /** 按 GRN 常见表格布局解析（行号/编码/描述/数量）。 */
    private List<LineItem> parseGrnPlainText(String[] lines) {
        List<LineItem> out = new ArrayList<LineItem>();
        List<String> tokens = new ArrayList<String>();

        for (String raw : lines) {
            String s = raw == null ? "" : raw.trim();
            if (s.isEmpty()) continue;
            if (s.startsWith("#")) continue;
            if (s.startsWith("Page ")) continue;
            tokens.add(s);
        }

        for (int i = 0; i + 5 < tokens.size(); i++) {
            if (!isInt(tokens.get(i))) continue;
            String code = tokens.get(i + 1);
            String desc = tokens.get(i + 2);
            String ordered = tokens.get(i + 4);
            String received = tokens.get(i + 5);

            if (!looksLikeCode(code)) continue;
            if (!isNumber(ordered) || !isNumber(received)) continue;

            LineItem li = new LineItem();
            li.lineId = tokens.get(i);
            li.sku = code;
            li.description = desc;
            li.qty = parseDouble(received);
            li.unitPrice = 0;
            li.amount = 0;
            li.gstRate = 0;
            li.gstAmount = 0;
            out.add(li);

            i += 5;
        }
        return out;
    }

    /** 按发票自然文本解析（qty code desc unit amount）。 */
    private List<LineItem> parseInvoicePlainText(String[] lines) {
        List<LineItem> out = new ArrayList<LineItem>();
        int idx = 1;

        for (String raw : lines) {
            String s = raw == null ? "" : raw.trim();
            if (s.isEmpty()) continue;
            if (!s.matches("^[A-Za-z0-9]+\\s+[A-Za-z0-9.]+\\s+.*\\$?[0-9]+(?:\\.[0-9]+)?\\s+\\$?[0-9]+(?:\\.[0-9]+)?$")) {
                continue;
            }

            String[] tok = s.split("\\s+");
            if (tok.length < 5) continue;

            String qtyTok = tok[0];
            String code = tok[1];
            double qty = parseQtyToken(qtyTok);
            if (qty <= 0 || !looksLikeCode(code)) continue;

            int amountPos = -1, unitPos = -1;
            for (int i = tok.length - 1; i >= 0; i--) {
                String t = tok[i].replace("$", "").replace(",", "");
                if (isNumber(t)) {
                    if (amountPos < 0) amountPos = i;
                    else {
                        unitPos = i;
                        break;
                    }
                }
            }
            if (unitPos < 0 || amountPos < 0 || unitPos <= 1) continue;

            StringBuilder desc = new StringBuilder();
            for (int i = 2; i < unitPos; i++) {
                if (i > 2) desc.append(' ');
                desc.append(tok[i]);
            }

            LineItem li = new LineItem();
            li.lineId = String.valueOf(idx++);
            li.sku = code;
            li.description = desc.toString().trim();
            li.qty = qty;
            li.unitPrice = parseDouble(tok[unitPos].replace("$", ""));
            li.amount = parseDouble(tok[amountPos].replace("$", ""));
            li.gstRate = 0;
            li.gstAmount = 0;
            if (li.amount <= 0 && li.qty > 0 && li.unitPrice > 0) li.amount = li.qty * li.unitPrice;
            out.add(li);
        }
        return out;
    }

    /** GRN 宽松解析：仅抓 code + description。 */
    private List<LineItem> parseGrnLoose(String[] lines) {
        List<String> codes = new ArrayList<String>();
        List<String> descs = new ArrayList<String>();
        boolean inCode = false;
        boolean inDesc = false;

        for (String raw : lines) {
            String s = raw == null ? "" : raw.trim();
            if (s.isEmpty()) continue;
            String low = s.toLowerCase();

            if (low.startsWith("no.") && low.contains("code")) {
                inCode = true;
                inDesc = false;
                continue;
            }
            if (low.equals("description") || low.startsWith("description ")) {
                inDesc = true;
                inCode = false;
                continue;
            }
            if (low.startsWith("date received") || low.startsWith("uom ordered") || low.startsWith("deliver to")) {
                inCode = false;
                inDesc = false;
            }

            if (inCode && s.matches("^\\d+\\s+[A-Za-z0-9.]+$")) {
                String[] p = s.split("\\s+");
                codes.add(p[p.length - 1]);
                continue;
            }

            if (inDesc && !s.matches("^\\d+$") && !low.startsWith("supplier") && !low.startsWith("order ref") && !low.startsWith("created by")) {
                descs.add(s);
            }
        }

        int n = Math.min(codes.size(), descs.size());
        List<LineItem> out = new ArrayList<LineItem>();
        for (int i = 0; i < n; i++) {
            LineItem li = new LineItem();
            li.lineId = String.valueOf(i + 1);
            li.sku = codes.get(i);
            li.description = descs.get(i);
            li.qty = 0;
            li.unitPrice = 0;
            li.amount = 0;
            li.gstRate = 0;
            li.gstAmount = 0;
            out.add(li);
        }
        return out;
    }

    /** OCR 容错：把 A/I/L 等误识别字符按 1 处理。 */
    private double parseQtyToken(String tok) {
        if (tok == null) return 0;
        String t = tok.trim().toUpperCase();
        if (t.isEmpty()) return 0;
        if (isNumber(t)) return parseDouble(t);
        if ("A".equals(t) || "AN".equals(t) || "I".equals(t) || "L".equals(t) || "|".equals(t)) return 1;
        return 0;
    }

    /** 是否纯整数字符串。 */
    private boolean isInt(String s) {
        return s != null && s.matches("\\d+");
    }

    /** 是否数值字符串。 */
    private boolean isNumber(String s) {
        return s != null && s.matches("-?\\d+(\\.\\d+)?");
    }

    /** 是否像商品编码（字母数字混合）。 */
    private boolean looksLikeCode(String s) {
        return s != null && s.matches("[A-Za-z0-9._-]{3,}");
    }

    /** 安全解析 double，失败返回 0。 */
    private double parseDouble(String s) {
        try {
            return Double.parseDouble(s.trim().replace(",", ""));
        } catch (Exception e) {
            return 0;
        }
    }
}
