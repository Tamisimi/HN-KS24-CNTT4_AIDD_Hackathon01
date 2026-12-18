package com.laundrygo.dto;

public class CustomerReportRow {
  private Long customerId;
  private String customerName;
  private int pickedUpCount;
  private int lateCount;
  private int totalAmount;

  public CustomerReportRow(Long customerId, String customerName, int pickedUpCount, int lateCount, int totalAmount) {
    this.customerId = customerId;
    this.customerName = customerName;
    this.pickedUpCount = pickedUpCount;
    this.lateCount = lateCount;
    this.totalAmount = totalAmount;
  }

  public Long getCustomerId() { return customerId; }
  public String getCustomerName() { return customerName; }
  public int getPickedUpCount() { return pickedUpCount; }
  public int getLateCount() { return lateCount; }
  public int getTotalAmount() { return totalAmount; }
}
