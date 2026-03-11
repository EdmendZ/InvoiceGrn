package com.edmend.invoicern.model;

public class LineItem {
    public String lineId;
    public String sku;
    public String description;
    public double qty;
    public double unitPrice;
    public double amount;
    public double gstRate;   // e.g. 10 means 10%
    public double gstAmount; // optional
}
