package com.edmend.invoicern.service;

import com.edmend.invoicern.mapper.InvoiceOnlyFeedbackMapper;
import com.edmend.invoicern.model.dto.InvoiceOnlyFeedbackDTO;
import org.springframework.stereotype.Service;

@Service
public class FeedbackPersistenceService {
    private final InvoiceOnlyFeedbackMapper mapper;

    public FeedbackPersistenceService(InvoiceOnlyFeedbackMapper mapper) {
        this.mapper = mapper;
    }

    public void save(String folder, String filename, String rating, String comment, Long totalMs, Long totalTokens, String ocrEngine) {
        InvoiceOnlyFeedbackDTO row = new InvoiceOnlyFeedbackDTO();
        row.setFolder(folder);
        row.setFilename(filename);
        row.setRating(rating);
        row.setComment(comment);
        row.setTotalMs(totalMs);
        row.setTotalTokens(totalTokens);
        row.setOcrEngine(ocrEngine);
        mapper.insert(row);
    }
}
