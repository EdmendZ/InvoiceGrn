package com.edmend.invoicern.service;

import com.edmend.invoicern.model.query.ZeemartCompareQuery;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 对外服务门面（Facade）。
 *
 * 目的：
 * 1) 给 controller 提供稳定方法签名，避免底层重构影响上层。
 * 2) 将复杂对账逻辑委托给 CompareEngine。
 */
@Service
public class CompareService {
    private final CompareEngine engine = new CompareEngine();

    /** two-way 文本对账入口：invoice vs grn。 */
    public Map<String, Object> compareText(String invoiceText, String grnText) {
        return engine.compareText(invoiceText, grnText);
    }

    /** Zeemart 结构化字段对账入口。 */
    public Map<String, Object> compareZeemart(ZeemartCompareQuery req) {
        return engine.compareZeemart(req);
    }

    /** OCR 文本字段抽取入口。 */
    public Map<String, Object> extractFields(String text, String docType) {
        return engine.extractFields(text, docType);
    }
}
