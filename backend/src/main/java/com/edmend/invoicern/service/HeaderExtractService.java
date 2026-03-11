package com.edmend.invoicern.service;

import java.util.*;

/**
 * 抬头字段抽取 + AU 标准字段映射服务。
 *
 * 不同供应商模板差异较大，允许缺省值和候选字段。
 */
public class HeaderExtractService {

    /**
     * 从 OCR 文本中提取发票抬头字段（ABN/发票号/日期/地址等）。
     */
    public Map<String, Object> extractInvoiceHeader(String text) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        String src = text == null ? "" : text;
        String[] lines = src.split("\\R");

        String abn = "";
        String invoiceNo = "";
        String invoiceDate = "";
        String dueDate = "";
        String poNumber = "";
        String orderNumber = "";
        String vendorName = "";
        String vendorPhone = "";
        String vendorEmail = "";
        String deliveryAddress = "";
        String billingAddress = "";
        String paymentTerms = "";
        String deliveryDate = "";
        String deliveryDocketNumber = "";
        String buyerAbn = "";
        String subtotalExGst = "";
        String gstAmount = "";
        String totalInclGst = "";
        String discount = "";
        Map<String, List<String>> fieldCandidates = new LinkedHashMap<String, List<String>>();

        for (int i = 0; i < lines.length; i++) {
            String s = lines[i] == null ? "" : lines[i].trim();
            if (s.isEmpty()) continue;
            String low = s.toLowerCase();

            if (low.contains("abn")) addCandidate(fieldCandidates, "abn", s);
            if (abn.isEmpty() && low.contains("abn")) {
                String digits = s.replaceAll("[^0-9]", "");
                if (digits.length() >= 11) abn = digits.substring(0, 11);
            }
            if (buyerAbn.isEmpty() && (low.contains("buyer abn") || low.contains("bill to abn") || low.contains("sold to abn"))) {
                String digits = s.replaceAll("[^0-9]", "");
                if (digits.length() >= 11) buyerAbn = digits.substring(0, 11);
            }

            if (low.matches(".*invoice\\s*(no|number).*")) addCandidate(fieldCandidates, "invoiceNumber", s);
            if (invoiceNo.isEmpty() && low.matches(".*invoice\\s*(no|number).*")) {
                invoiceNo = pickTokenAfterColonOrLastWord(s);
                if (invoiceNo.isEmpty() && i + 1 < lines.length) invoiceNo = lines[i + 1].trim();
            }

            if (low.matches(".*(po\\s*number|purchase\\s*order).*")) addCandidate(fieldCandidates, "orderNumber", s);
            if (poNumber.isEmpty() && low.matches(".*(po\\s*number|purchase\\s*order).*")) {
                poNumber = pickTokenAfterColonOrLastWord(s);
                if (poNumber.isEmpty() && i + 1 < lines.length) poNumber = lines[i + 1].trim();
            }

            if (low.matches(".*order\\s*number.*")) addCandidate(fieldCandidates, "orderNumber", s);
            if (orderNumber.isEmpty() && low.matches(".*order\\s*number.*")) {
                orderNumber = pickTokenAfterColonOrLastWord(s);
                if (orderNumber.isEmpty() && i + 1 < lines.length) orderNumber = lines[i + 1].trim();
            }

            if (low.contains("invoice date")) addCandidate(fieldCandidates, "invoiceDate", s);
            if (invoiceDate.isEmpty() && low.contains("invoice date")) {
                String d = findDateToken(s);
                if (d.isEmpty() && i + 1 < lines.length) d = findDateToken(lines[i + 1]);
                invoiceDate = d;
            }

            if (low.contains("due date")) addCandidate(fieldCandidates, "dueDate", s);
            if (dueDate.isEmpty() && low.contains("due date")) {
                String d = findDateToken(s);
                if (d.isEmpty() && i + 1 < lines.length) d = findDateToken(lines[i + 1]);
                dueDate = d;
            }

            if (low.contains("delivery date") || low.contains("date delivered")) addCandidate(fieldCandidates, "deliveryDate", s);
            if (deliveryDate.isEmpty() && (low.contains("delivery date") || low.contains("date delivered"))) {
                String d = findDateToken(s);
                if (d.isEmpty() && i + 1 < lines.length) d = findDateToken(lines[i + 1]);
                deliveryDate = d;
            }

            if (low.contains("docket")) {
                addCandidate(fieldCandidates, "deliveryDocketNumber", s);
                if (deliveryDocketNumber.isEmpty()) deliveryDocketNumber = pickTokenAfterColonOrLastWord(s);
            }

            if (low.contains("payment terms") || low.matches("^terms.*") || low.contains("net 30") || low.contains("eom")) {
                addCandidate(fieldCandidates, "paymentTerms", s);
                if (paymentTerms.isEmpty()) paymentTerms = pickTokenAfterColonOrLastWord(s);
            }

            if (low.contains("phone") || low.contains("tel")) addCandidate(fieldCandidates, "phone", s);
            if (vendorPhone.isEmpty() && (low.contains("phone") || low.contains("tel"))) {
                vendorPhone = s.replaceAll(".*(?i)(phone|tel)\\s*[:：]?", "").trim();
            }

            if (s.contains("@")) addCandidate(fieldCandidates, "email", s);
            if (vendorEmail.isEmpty() && s.contains("@")) {
                vendorEmail = s.trim();
            }

            if (subtotalExGst.isEmpty() && low.contains("subtotal")) {
                subtotalExGst = findMoneyToken(s);
            }
            if (gstAmount.isEmpty() && low.startsWith("gst")) {
                gstAmount = findMoneyToken(s);
            }
            if (totalInclGst.isEmpty() && (low.contains("total (incl gst)") || low.matches("^total.*"))) {
                totalInclGst = findMoneyToken(s);
            }
            if (discount.isEmpty() && low.contains("discount")) {
                discount = findMoneyToken(s);
            }
        }

        for (int i = 0; i < lines.length && i < 12; i++) {
            String s = lines[i] == null ? "" : lines[i].trim();
            if (s.isEmpty()) continue;
            String low = s.toLowerCase();
            if (low.contains("tax invoice") || low.contains("invoice") || low.contains("bill") || low.contains("ship") || low.contains("abn")) continue;
            if (s.matches(".*\\d.*")) continue;
            if (s.length() < 3) continue;
            vendorName = s;
            break;
        }

        deliveryAddress = firstNonEmpty(
                collectAddressBlock(lines, "deliver to"),
                collectAddressBlock(lines, "delivery address"),
                collectAddressBlock(lines, "ship to")
        );
        billingAddress = firstNonEmpty(
                collectAddressBlock(lines, "sold to"),
                collectAddressBlock(lines, "billing information"),
                collectAddressBlock(lines, "bill to")
        );
        if (!deliveryAddress.isEmpty()) addCandidate(fieldCandidates, "deliverTo", deliveryAddress);
        if (!billingAddress.isEmpty()) addCandidate(fieldCandidates, "soldTo", billingAddress);

        out.put("vendorName", vendorName);
        out.put("abn", abn);
        out.put("invoiceNo", invoiceNo);
        out.put("invoiceNumber", invoiceNo);
        out.put("invoiceDate", invoiceDate);
        out.put("dueDate", dueDate);
        out.put("poNumber", poNumber);
        out.put("orderNumber", firstNonEmpty(orderNumber, poNumber));
        out.put("vendorPhone", vendorPhone);
        out.put("phone", vendorPhone);
        out.put("vendorEmail", vendorEmail);
        out.put("deliveryAddress", deliveryAddress);
        out.put("deliverTo", deliveryAddress);
        out.put("billingAddress", billingAddress);
        out.put("soldTo", billingAddress);
        out.put("paymentTerms", paymentTerms);
        out.put("deliveryDate", deliveryDate);
        out.put("deliveryDocketNumber", deliveryDocketNumber);
        out.put("buyerAbn", buyerAbn);
        out.put("discount", discount);
        out.put("subtotalExGst", subtotalExGst);
        out.put("gstAmount", gstAmount);
        out.put("totalInclGst", totalInclGst);
        out.put("fieldCandidates", fieldCandidates);
        return out;
    }

    /**
     * 将内部字段映射为 AU 标准结构。
     * GST 可能缺失，需根据税率或金额关系进行推断。
     */
    public Map<String, Object> buildAuStandardExtract(Map<String, Object> header, List<Map<String, Object>> items) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("supplier_name", str(header.get("vendorName")));
        m.put("supplier_abn", str(header.get("abn")));
        m.put("supplier_address", str(firstNonEmpty(str(header.get("deliveryAddress")), str(header.get("billingAddress")))));
        m.put("supplier_phone", str(firstNonEmpty(str(header.get("phone")), str(header.get("vendorPhone")))));

        m.put("invoice_number", str(firstNonEmpty(str(header.get("invoiceNumber")), str(header.get("invoiceNo")))));
        m.put("invoice_date", toAuDate(str(header.get("invoiceDate"))));
        m.put("due_date", toAuDate(str(header.get("dueDate"))));
        m.put("purchase_order_number", str(firstNonEmpty(str(header.get("orderNumber")), str(header.get("poNumber")))));
        m.put("delivery_date", toAuDate(str(header.get("deliveryDate"))));
        m.put("delivery_docket_number", str(header.get("deliveryDocketNumber")));
        m.put("payment_terms", str(header.get("paymentTerms")));

        m.put("buyer_name", firstLine(str(firstNonEmpty(str(header.get("soldTo")), str(header.get("billingAddress"))))));
        m.put("buyer_abn", str(header.get("buyerAbn")));
        m.put("delivery_address", str(firstNonEmpty(str(header.get("deliverTo")), str(header.get("deliveryAddress")))));

        List<Map<String, Object>> lines = new ArrayList<Map<String, Object>>();
        double lineSubtotal = 0;
        double lineGst = 0;
        for (Map<String, Object> r : items) {
            Map<String, Object> li = new LinkedHashMap<String, Object>();
            String desc = str(r.get("itemDescription"));
            double qty = parseDouble(str(r.get("quantity")));
            double unitPrice = parseDouble(str(r.get("unitPrice")));
            double amount = parseDouble(str(r.get("lineAmount")));
            double gstRate = parseDouble(str(r.get("gstRate")));
            double gstAmt = parseDouble(str(r.get("gstAmount")));

            double inferredSubtotal = amount;
            if (inferredSubtotal <= 0 && qty > 0 && unitPrice > 0) {
                inferredSubtotal = qty * unitPrice;
            }

            if (gstAmt <= 0 && gstRate > 0 && inferredSubtotal > 0) {
                gstAmt = inferredSubtotal * (gstRate / 100.0);
            }
            // 如果未给 gstAmount，则尝试从 amount 与 qty*unitPrice 的差值反推 GST（常见税内价场景）
            if (gstAmt <= 0 && qty > 0 && unitPrice > 0 && amount > 0) {
                double ex = qty * unitPrice;
                if (amount > ex * 1.08 && amount < ex * 1.12) {
                    gstAmt = amount - ex;
                    inferredSubtotal = ex;
                }
            }

            String gstApplicable;
            if (gstAmt > 0.0001) gstApplicable = "Y";
            else if (inferredSubtotal > 0) gstApplicable = "N";
            else gstApplicable = "N";

            li.put("line_number", str(r.get("lineNo")));
            li.put("item_code", str(r.get("skuCode")));
            li.put("item_description", desc);
            li.put("unit_of_measure", inferUom(desc));
            li.put("quantity", round2(qty));
            li.put("unit_price", round2(unitPrice));
            li.put("line_subtotal", round2(inferredSubtotal));
            li.put("gst_applicable", gstApplicable);
            li.put("gst_amount", round2(gstAmt));
            li.put("gst_inferred", gstRate > 0 || (qty > 0 && unitPrice > 0 && amount > 0 && gstAmt > 0));
            lines.add(li);

            lineSubtotal += inferredSubtotal;
            lineGst += gstAmt;
        }

        m.put("line_items", lines);
        m.put("subtotal_ex_gst", nonEmptyOrNumber(header.get("subtotalExGst"), lineSubtotal));
        m.put("total_gst", nonEmptyOrNumber(header.get("gstAmount"), lineGst));
        m.put("total_amount_inc_gst", nonEmptyOrNumber(header.get("totalInclGst"), lineSubtotal + lineGst));
        m.put("amount_due", nonEmptyOrNumber(header.get("totalInclGst"), lineSubtotal + lineGst));
        m.put("credit_applied", str(header.get("discount")));
        return m;
    }

    /** 优先取冒号后的值，取不到则取末尾 token。 */
    private String pickTokenAfterColonOrLastWord(String s) {
        if (s == null) return "";
        int idx = s.indexOf(':');
        if (idx >= 0 && idx + 1 < s.length()) {
            return s.substring(idx + 1).trim();
        }
        String[] t = s.trim().split("\\s+");
        return t.length == 0 ? "" : t[t.length - 1];
    }

    /** 在字符串中提取日期 token（多格式兼容）。 */
    private String findDateToken(String s) {
        if (s == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4}|\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}|\\d{1,2}\\s+[A-Za-z]{3,9}\\s+\\d{2,4})")
                .matcher(s);
        if (m.find()) return m.group(1);
        return "";
    }

    /** 在字符串中提取最后一个金额 token。 */
    private String findMoneyToken(String s) {
        if (s == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("[-+]?\\$?\\d{1,3}(?:,\\d{3})*(?:\\.\\d{2})|[-+]?\\$?\\d+(?:\\.\\d{2})")
                .matcher(s.replace(" ", ""));
        String last = "";
        while (m.find()) {
            last = m.group();
        }
        return last;
    }

    /**
     * 从标题行（如 deliver to / bill to）后抓取最多 5 行地址块。
     */
    private String collectAddressBlock(String[] lines, String titleLower) {
        for (int i = 0; i < lines.length; i++) {
            String s = lines[i] == null ? "" : lines[i].trim();
            if (s.isEmpty()) continue;
            if (!s.toLowerCase().contains(titleLower)) continue;
            List<String> block = new ArrayList<String>();
            for (int j = i + 1; j < Math.min(lines.length, i + 6); j++) {
                String v = lines[j] == null ? "" : lines[j].trim();
                if (v.isEmpty()) break;
                String low = v.toLowerCase();
                if (low.contains("invoice") || low.contains("po number") || low.contains("order number") || low.contains("qty") || low.contains("code") || low.contains("description")) break;
                block.add(v);
            }
            return String.join(", ", block);
        }
        return "";
    }

    /** 返回第一个非空字符串。 */
    private String firstNonEmpty(String... vals) {
        if (vals == null) return "";
        for (String v : vals) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    /** 收集候选值，去重保存。 */
    private void addCandidate(Map<String, List<String>> m, String key, String val) {
        if (m == null || key == null || val == null) return;
        String v = val.trim();
        if (v.isEmpty()) return;
        List<String> arr = m.get(key);
        if (arr == null) {
            arr = new ArrayList<String>();
            m.put(key, arr);
        }
        if (!arr.contains(v)) arr.add(v);
    }

    private String firstLine(String s) {
        if (s == null) return "";
        int i = s.indexOf(',');
        if (i < 0) return s.trim();
        return s.substring(0, i).trim();
    }

    private Object nonEmptyOrNumber(Object candidate, double fallback) {
        String s = str(candidate);
        return s.isEmpty() ? round2(fallback) : s;
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private String inferUom(String desc) {
        String d = desc == null ? "" : desc.toLowerCase();
        if (d.contains("kg")) return "kg";
        if (d.contains("dozen")) return "dozen";
        if (d.contains("carton") || d.contains("ctn")) return "carton";
        if (d.contains("case")) return "case";
        return "ea";
    }

    /** 归一日期到 AU 常用 dd/MM/yyyy。 */
    private String toAuDate(String s) {
        if (s == null || s.trim().isEmpty()) return "";
        String v = s.trim().replace('-', '/');
        String[] p = v.split("/");
        if (p.length == 3) {
            if (p[0].length() == 4) {
                return two(p[2]) + "/" + two(p[1]) + "/" + p[0];
            }
            if (p[2].length() == 4) {
                return two(p[0]) + "/" + two(p[1]) + "/" + p[2];
            }
        }
        return v;
    }

    private String two(String s) {
        String x = s == null ? "" : s.trim();
        return x.length() == 1 ? "0" + x : x;
    }

    /** 安全解析 double，失败返回 0。 */
    private double parseDouble(String s) {
        try {
            return Double.parseDouble(s.trim().replace(",", ""));
        } catch (Exception e) {
            return 0;
        }
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
