package com.example.warehouse;

public class Product {
    public int id;
    public String name;
    public String barcode;
    public int quantity;

    @Override
    public String toString() {
        String code = (barcode == null || barcode.isEmpty()) ? "" : "\nштрихкод: " + barcode;
        return name + " — " + quantity + " шт." + code;
    }
}
