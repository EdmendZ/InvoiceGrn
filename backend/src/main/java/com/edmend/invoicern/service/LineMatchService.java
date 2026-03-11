package com.edmend.invoicern.service;

import com.edmend.invoicern.model.LineItem;
import com.edmend.invoicern.model.ZeemartLineItem;

import java.util.*;

/**
 * 行级匹配与差异判定服务。
 *
 * 关键点：
 * - 先做 SKU 匹配，再辅以描述相似度。
 * - 对数量/单价/金额使用容差比较，降低 OCR 小误差导致的误报。
 */
public class LineMatchService {

    /** 将 Zeemart 行对象转换为内部统一 LineItem。 */
    public List<LineItem> fromZeemart(List<ZeemartLineItem> rows) {
        List<LineItem> out = new ArrayList<LineItem>();
        if (rows == null) return out;
        int idx = 1;
        for (ZeemartLineItem z : rows) {
            if (z == null) continue;
            LineItem li = new LineItem();
            li.lineId = (z.lineNo == null || z.lineNo.trim().isEmpty()) ? String.valueOf(idx) : z.lineNo;
            li.sku = z.skuCode == null ? "" : z.skuCode;
            li.description = z.itemDescription == null ? "" : z.itemDescription;
            li.qty = z.quantity;
            li.unitPrice = z.unitPrice;
            li.amount = z.lineAmount;
            if (li.amount <= 0 && li.qty > 0 && li.unitPrice > 0) {
                li.amount = li.qty * li.unitPrice;
            }
            out.add(li);
            idx++;
        }
        return out;
    }

    /**
     * two-way 行对账（invoice vs grn/rn）。
     */
    public Map<String, Object> compareLines(List<LineItem> inv, List<LineItem> rn) {
        boolean[] rnUsed = new boolean[rn.size()];
        List<Map<String, Object>> discrepancies = new ArrayList<Map<String, Object>>();
        int matched = 0;

        for (LineItem i : inv) {
            int best = findBestBySkuOrDesc(i, rn, rnUsed);
            if (best < 0) {
                discrepancies.add(mapOf("type", "MISSING_IN_GRN", "invoice_line", i.lineId, "description", i.description));
                continue;
            }
            rnUsed[best] = true;
            matched++;
            LineItem r = rn.get(best);

            boolean rnHasQty = r.qty > 0;
            if (rnHasQty && !close(i.qty, r.qty, 0.03, 0.01)) {
                discrepancies.add(mapOf("type", "QTY_MISMATCH", "invoice_line", i.lineId, "grn_line", r.lineId, "invoice_qty", i.qty, "grn_qty", r.qty));
            }

            boolean rnHasPrice = r.unitPrice > 0;
            boolean rnHasAmount = r.amount > 0;

            if (rnHasPrice && !close(i.unitPrice, r.unitPrice, 0.03, 0.02)) {
                discrepancies.add(mapOf("type", "UNIT_PRICE_MISMATCH", "invoice_line", i.lineId, "grn_line", r.lineId, "invoice_unit_price", i.unitPrice, "grn_unit_price", r.unitPrice));
            }
            if (rnHasAmount && !close(i.amount, r.amount, 0.03, 0.05)) {
                discrepancies.add(mapOf("type", "LINE_AMOUNT_MISMATCH", "invoice_line", i.lineId, "grn_line", r.lineId, "invoice_amount", i.amount, "grn_amount", r.amount));
            }
        }

        for (int j = 0; j < rn.size(); j++) {
            if (!rnUsed[j]) {
                LineItem r = rn.get(j);
                discrepancies.add(mapOf("type", "EXTRA_IN_GRN", "grn_line", r.lineId, "description", r.description));
            }
        }

        double invTotal = inv.stream().mapToDouble(x -> x.amount).sum();
        double rnTotal = rn.stream().mapToDouble(x -> x.amount).sum();

        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        summary.put("invoice_no", "AUTO-INVOICE");
        summary.put("grn_no", "AUTO-GRN");
        summary.put("matched_lines", matched);
        summary.put("invoice_lines", inv.size());
        summary.put("grn_lines", rn.size());
        summary.put("discrepancy_count", discrepancies.size());
        summary.put("invoice_total", round2(invTotal));
        summary.put("grn_total", round2(rnTotal));
        summary.put("total_gap", round2(invTotal - rnTotal));
        summary.put("pass", discrepancies.isEmpty());

        String decision = resolveTwoWayDecision(discrepancies);
        summary.put("decision", decision);
        summary.put("mode", "two-way");

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("mode", "two-way");
        out.put("summary", summary);
        out.put("discrepancies", discrepancies);
        return out;
    }

    /**
     * 在候选集中找最佳匹配：
     * - 有 SKU 时：SKU 分数为主，描述相似度为辅。
     * - 无 SKU 时：仅看描述相似度。
     */
    private int findBestBySkuOrDesc(LineItem target, List<LineItem> candidates, boolean[] used) {
        int best = -1;
        double bestScore = -1;
        boolean hasSku = target.sku != null && !target.sku.trim().isEmpty();
        for (int i = 0; i < candidates.size(); i++) {
            if (used[i]) continue;
            LineItem c = candidates.get(i);
            double descSim = similarity(target.description, c.description);
            double score;
            if (hasSku) {
                double skuScore = 0;
                if (target.sku.equalsIgnoreCase(c.sku)) skuScore = 0.8;
                else if (skuNear(target.sku, c.sku)) skuScore = 0.65;
                score = skuScore + descSim * 0.2;
            } else {
                score = descSim;
            }
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        double threshold = hasSku ? 0.55 : 0.45;
        return bestScore >= threshold ? best : -1;
    }

    /** 基于分词集合的 Jaccard 相似度。 */
    private double similarity(String a, String b) {
        a = norm(a);
        b = norm(b);
        if (a.equals(b)) return 1.0;
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        Set<String> sa = new HashSet<String>(Arrays.asList(a.split(" ")));
        Set<String> sb = new HashSet<String>(Arrays.asList(b.split(" ")));
        int inter = 0;
        for (String t : sa) if (sb.contains(t)) inter++;
        int union = sa.size() + sb.size() - inter;
        return union == 0 ? 0 : (double) inter / union;
    }

    /** 文本标准化：小写、去符号、压缩空格。 */
    private String norm(String s) {
        return Optional.ofNullable(s).orElse("").toLowerCase().replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** 相对+绝对容差比较，避免小数误差误报。 */
    private boolean close(double a, double b, double rel, double absTol) {
        return Math.abs(a - b) <= Math.max(absTol, rel * Math.max(Math.max(Math.abs(a), Math.abs(b)), 1.0));
    }

    /**
     * SKU 近似匹配：容忍 OCR 常见字符误识别（O/0, I/1, S/5）及 1 位偏差。
     */
    private boolean skuNear(String a, String b) {
        if (a == null || b == null) return false;
        String x = normalizeSku(a);
        String y = normalizeSku(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        if (x.equals(y)) return true;
        if (x.startsWith(y) || y.startsWith(x)) return true;
        if (Math.abs(x.length() - y.length()) == 1) {
            String shorter = x.length() < y.length() ? x : y;
            String longer = x.length() < y.length() ? y : x;
            if (longer.startsWith(shorter)) return true;
        }
        if (x.length() == y.length()) {
            int diff = 0;
            for (int i = 0; i < x.length(); i++) {
                if (x.charAt(i) != y.charAt(i)) diff++;
                if (diff > 1) break;
            }
            if (diff <= 1) return true;
        }
        return false;
    }

    /** SKU 归一化：去符号并处理 OCR 常见混淆字符。 */
    private String normalizeSku(String s) {
        String t = s == null ? "" : s.trim().toUpperCase();
        t = t.replaceAll("[^A-Z0-9]", "");
        t = t.replace('O', '0');
        t = t.replace('I', '1');
        t = t.replace('L', '1');
        t = t.replace('S', '5');
        return t;
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private Map<String, Object> mapOf(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    /** two-way 最终决策：无差异 AUTO_PASS，硬差异 BLOCK，其余 REVIEW。 */
    private String resolveTwoWayDecision(List<Map<String, Object>> discrepancies) {
        if (discrepancies == null || discrepancies.isEmpty()) return "AUTO_PASS";
        for (Map<String, Object> d : discrepancies) {
            Object t = d.get("type");
            if (t == null) continue;
            String type = String.valueOf(t);
            if ("MISSING_IN_GRN".equals(type) || "EXTRA_IN_GRN".equals(type)) {
                return "BLOCK";
            }
        }
        return "REVIEW";
    }
}
