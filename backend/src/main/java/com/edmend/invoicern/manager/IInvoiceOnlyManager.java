package com.edmend.invoicern.manager;

import java.nio.file.Path;
import java.util.Map;

public interface IInvoiceOnlyManager {
    Map<String, Object> listFolders() throws Exception;

    Map<String, Object> listSamples(String folder) throws Exception;

    Path resolveSampleFile(String folder, String filename) throws Exception;

    Map<String, Object> getExpected(String folder, String filename) throws Exception;

    Map<String, Object> saveExpected(String folder, String filename, String expected) throws Exception;

    Map<String, Object> runQwen(String folder, String filename) throws Exception;

    Map<String, Object> saveFeedback(String folder, String filename, String rating, String comment, Object totalMs, Object totalTokens) throws Exception;
}
