package com.edmend.invoicern.mapper;

import com.edmend.invoicern.model.dto.InvoiceOnlyFeedbackDTO;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface InvoiceOnlyFeedbackMapper {
    int insert(InvoiceOnlyFeedbackDTO row);
}
