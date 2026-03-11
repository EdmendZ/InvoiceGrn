package com.edmend.invoicern.ocr;

import java.io.File;

public interface OcrAdapter {
    String name();
    String extractText(File file) throws Exception;

    default OcrExtractResult extractWithMeta(File file) throws Exception {
        return OcrExtractResult.ofText(extractText(file));
    }
}
