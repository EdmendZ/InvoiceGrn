package com.edmend.invoicern.manager;

import com.edmend.invoicern.model.CompareFileResponse;
import org.springframework.web.multipart.MultipartFile;

public interface ICompareManager {
    CompareFileResponse runCompare(MultipartFile invoice, MultipartFile grn, String ocrEngine) throws Exception;
}
