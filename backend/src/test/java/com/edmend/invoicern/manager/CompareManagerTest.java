package com.edmend.invoicern.manager;

import com.edmend.invoicern.model.CompareFileResponse;
import com.edmend.invoicern.ocr.DefaultOcrResolver;
import com.edmend.invoicern.service.CompareService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

public class CompareManagerTest {

    @Test
    void should_compare_with_mock_engine() throws Exception {
        CompareManager manager = new CompareManager(new CompareService(), new DefaultOcrResolver());

        String invoice = "APL|Apple|2|10|20\n";
        String rn = "APL|Apple|2|10|20\n";

        MockMultipartFile invFile = new MockMultipartFile("invoice", "invoice.txt", "text/plain", invoice.getBytes());
        MockMultipartFile rnFile = new MockMultipartFile("rn", "rn.txt", "text/plain", rn.getBytes());

        CompareFileResponse resp = manager.runCompare(invFile, rnFile, "mock");

        Assertions.assertNotNull(resp);
        Assertions.assertEquals("mock", resp.ocrEngine);
        Assertions.assertNotNull(resp.result);
        Assertions.assertTrue(resp.totalMs >= 0);
    }
}
