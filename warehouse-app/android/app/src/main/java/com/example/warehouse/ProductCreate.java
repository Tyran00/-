package com.example.warehouse;

public class ProductCreate {
    public String name;
    public String barcode;
    public int quantity;

    public ProductCreate(String name, String barcode, int quantity) {
        this.name = name;
        this.barcode = barcode;
        this.quantity = quantity;
    }
}
