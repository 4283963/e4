package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Point {
    private double x;
    private double y;

    public double distanceTo(Point other) {
        return Math.hypot(other.x - this.x, other.y - this.y);
    }
}
