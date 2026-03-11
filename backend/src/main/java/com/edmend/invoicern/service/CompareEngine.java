package com.edmend.invoicern.service;

import com.edmend.invoicern.model.LineItem;
import com.edmend.invoicern.model.query.ZeemartCompareQuery;

import java.util.*;

/**
 * 对账引擎编排层。
 *
 * 仅负责“流程串联”：
 * - 文档解析（DocumentParseService）
 * - 行级匹配/差异判定（LineMatchService）
 * - 抬头与 AU 标准字段映射（HeaderExtractService）
 */
public class CompareEngine {

    private final LineMatchService lineMatchService = new LineMatchService();
    private final HeaderExtractService headerExtractService = new HeaderExtractService();
    private final DocumentParseService documentParseService = new DocumentParseService();

    /**
     * 文本对账入口：当前业务固定为 two-way（invoice vs grn）。
     */
    public Map<String, Object> compareText(String invoiceText, String grnText) {
        List<LineItem> inv = documentParseService.parse(invoiceText);
        List<LineItem> grn = documentParseService.parse(grnText);
        return lineMatchService.compareLines(inv, grn);
    }

    /**
     * Zeemart 字段对账（invoiceLines vs grnLines）。
     */
    public Map<String, Object> compareZeemart(ZeemartCompareQuery req) {
        List<LineItem> inv = lineMatchService.fromZeemart(req.invoiceLines);
        List<LineItem> rn = lineMatchService.fromZeemart(req.grnLines);

        // Optimized for current business scope: two-way matching (Invoice vs Receive Note)
        Map<String, Object> core = lineMatchService.compareLines(inv, rn);

        Map<String, Object> context = new LinkedHashMap<String, Object>();
        context.put("supplierName", req.supplierName);
        context.put("outletName", req.outletName);
        context.put("invoiceNo", req.invoiceNo);
        context.put("invoiceDate", req.invoiceDate);
        context.put("dueDate", req.dueDate);
        context.put("currency", req.currency == null ? "AUD" : req.currency);
        context.put("totalAmount", req.totalAmount);

        core.put("context", context);
        core.put("fieldStandard", "zeemart-aligned-v1");
        return core;
    }


    /**
     * OCR 文本字段抽取入口：返回 header + lines + auStandard。
     */
    public Map<String, Object> extractFields(String text, String docType) {
        List<LineItem> lines = documentParseService.parseForDocType(text, docType);
        List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
        for (LineItem li : lines) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("lineNo", li.lineId);
            row.put("skuCode", li.sku);
            row.put("itemDescription", li.description);
            row.put("quantity", li.qty);
            row.put("unitPrice", round2(li.unitPrice));
            row.put("lineAmount", round2(li.amount));
            row.put("gstRate", round2(li.gstRate));
            row.put("gstAmount", round2(li.gstAmount));
            row.put("gstRateValid", (li.gstRate == 0 || li.gstRate == 10));
            items.add(row);
        }

        Map<String, Object> header = headerExtractService.extractInvoiceHeader(text);

        Map<String, Object> au = headerExtractService.buildAuStandardExtract(header, items);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("docType", documentParseService.normalizeDocType(docType));
        out.put("header", header);
        out.put("vendorName", header.get("vendorName"));
        out.put("abn", header.get("abn"));
        out.put("invoiceNo", header.get("invoiceNo"));
        out.put("invoiceDate", header.get("invoiceDate"));
        out.put("lineCount", items.size());
        out.put("lines", items);
        out.put("auStandard", au);
        return out;
    }

    /** 统一金额展示：保留两位小数。 */
    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

}
