package com.progyan.tiffinly.ui.demo;

/** One line of a demo cart or order: a snapshotted name and unit price plus a quantity. */
public record DemoLine(String itemId, String name, long unitPaisa, int quantity) {

    public long lineTotalPaisa() {
        return unitPaisa * quantity;
    }

    public DemoLine withQuantity(int next) {
        return new DemoLine(itemId, name, unitPaisa, next);
    }
}
