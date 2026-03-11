package com.edmend.invoicern.service;

import com.edmend.invoicern.mapper.InvoiceOnlyExpectedMapper;
import com.edmend.invoicern.model.dto.InvoiceOnlyExpectedDTO;
import org.springframework.stereotype.Service;

@Service
public class ExpectedPersistenceService {
    private final InvoiceOnlyExpectedMapper mapper;

    public ExpectedPersistenceService(InvoiceOnlyExpectedMapper mapper) {
        this.mapper = mapper;
    }

    public String getExpected(String folder, String filename) {
        InvoiceOnlyExpectedDTO row = mapper.findOne(folder, filename);
        return row == null || row.getExpectedJson() == null ? "" : row.getExpectedJson();
    }

    public void saveExpected(String folder, String filename, String expectedJson) {
        InvoiceOnlyExpectedDTO row = new InvoiceOnlyExpectedDTO();
        row.setFolder(folder);
        row.setFilename(filename);
        row.setExpectedJson(expectedJson);
        mapper.upsert(row);
    }
}
