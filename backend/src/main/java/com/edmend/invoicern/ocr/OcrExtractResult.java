package com.edmend.invoicern.ocr;

public class OcrExtractResult {
    public String text;
    public Long promptTokens;
    public Long completionTokens;
    public Long totalTokens;

    public static OcrExtractResult ofText(String text) {
        OcrExtractResult r = new OcrExtractResult();
        r.text = text;
        return r;
    }
}
