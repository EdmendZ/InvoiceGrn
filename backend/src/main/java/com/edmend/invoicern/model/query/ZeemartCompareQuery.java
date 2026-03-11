package com.edmend.invoicern.model.query;

import com.edmend.invoicern.model.ZeemartLineItem;

import java.util.List;

public class ZeemartCompareQuery {
    public String supplierName;
    public String outletName;
    public String invoiceNo;
    public String invoiceDate;
    public String dueDate;
    public String currency;
    public Double totalAmount;

    public List<ZeemartLineItem> invoiceLines;
    public List<ZeemartLineItem> grnLines;
}
