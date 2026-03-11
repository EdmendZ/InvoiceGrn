package com.edmend.invoicern.mapper;

import com.edmend.invoicern.model.dto.InvoiceOnlyExpectedDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface InvoiceOnlyExpectedMapper {
    InvoiceOnlyExpectedDTO findOne(@Param("folder") String folder, @Param("filename") String filename);

    int upsert(InvoiceOnlyExpectedDTO row);
}
