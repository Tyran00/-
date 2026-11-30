package com.example.warehouse;

public class MovementRequest {
    public String type; // "in" или "out"
    public int quantity;

    public MovementRequest(String type, int quantity) {
        this.type = type;
        this.quantity = quantity;
    }
}
