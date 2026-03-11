package com.edmend.invoicern.model;

import java.util.Map;

public class CompareFileResponse {
    public String mode;
    public String ocrEngine;
    public String invoiceRawText;
    public String grnRawText;
    public Map<String, Object> result;

    // timing metrics (ms)
    public long invoiceOcrMs;
    public long grnOcrMs;
    public long compareMs;
    public long totalMs;

    // token usage (when provider returns it)
    public Long promptTokens;
    public Long completionTokens;
    public Long totalTokens;

    // page count for this request (invoice + grn)
    public Integer invoicePages;
    public Integer grnPages;
    public Integer totalPages;

    // optional diagnostics
    public boolean fallbackUsed;
    public String warning;
}
