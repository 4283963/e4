package com.agv.dispatch.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class NoGoZone {
    private String id;
    private String mapId;
    private String name;
    private Rectangle area;
    private ZoneType type;
    private ZoneStatus status;
    private String reason;
    private long createdAt;
    private long expiresAt;
    private String createdBy;

    public enum ZoneType {
        TEMPORARY_OBSTACLE,
        MAINTENANCE_AREA,
        SPILL_HAZARD,
        CONSTRUCTION_ZONE,
        CUSTOM
    }

    public enum ZoneStatus {
        ACTIVE,
        EXPIRED,
        CLEARED
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Rectangle {
        private double minX;
        private double minY;
        private double maxX;
        private double maxY;

        public boolean contains(Point point) {
            return point.getX() >= minX && point.getX() <= maxX &&
                   point.getY() >= minY && point.getY() <= maxY;
        }

        public boolean contains(double x, double y) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY;
        }

        public boolean intersects(Rectangle other) {
            return this.minX < other.maxX && this.maxX > other.minX &&
                   this.minY < other.maxY && this.maxY > other.minY;
        }

        public double getWidth() {
            return maxX - minX;
        }

        public double getHeight() {
            return maxY - minY;
        }
    }

    public static NoGoZone create(String mapId, String name, Rectangle area,
                                  ZoneType type, String reason, long durationMs, String createdBy) {
        NoGoZone zone = new NoGoZone();
        zone.setId(UUID.randomUUID().toString());
        zone.setMapId(mapId);
        zone.setName(name);
        zone.setArea(area);
        zone.setType(type);
        zone.setStatus(ZoneStatus.ACTIVE);
        zone.setReason(reason);
        zone.setCreatedAt(System.currentTimeMillis());
        zone.setExpiresAt(durationMs > 0 ? System.currentTimeMillis() + durationMs : 0);
        zone.setCreatedBy(createdBy);
        return zone;
    }

    public boolean isActive() {
        if (status != ZoneStatus.ACTIVE) {
            return false;
        }
        if (expiresAt > 0 && System.currentTimeMillis() > expiresAt) {
            status = ZoneStatus.EXPIRED;
            return false;
        }
        return true;
    }

    public boolean containsPoint(Point point) {
        return area.contains(point);
    }

    public boolean containsPoint(double x, double y) {
        return area.contains(x, y);
    }

    public boolean intersectsPath(Path path) {
        if (path == null || path.getWaypoints() == null) {
            return false;
        }
        for (TimePoint wp : path.getWaypoints()) {
            if (area.contains(wp.getPosition())) {
                return true;
            }
        }
        return false;
    }

    public boolean isOnPathSegment(Point from, Point to) {
        return lineIntersectsRectangle(from.getX(), from.getY(), to.getX(), to.getY(), area);
    }

    private boolean lineIntersectsRectangle(double x1, double y1, double x2, double y2, Rectangle rect) {
        if (rect.contains(x1, y1) || rect.contains(x2, y2)) {
            return true;
        }

        return lineIntersectsLine(x1, y1, x2, y2, rect.getMinX(), rect.getMinY(), rect.getMaxX(), rect.getMinY()) ||
               lineIntersectsLine(x1, y1, x2, y2, rect.getMaxX(), rect.getMinY(), rect.getMaxX(), rect.getMaxY()) ||
               lineIntersectsLine(x1, y1, x2, y2, rect.getMaxX(), rect.getMaxY(), rect.getMinX(), rect.getMaxY()) ||
               lineIntersectsLine(x1, y1, x2, y2, rect.getMinX(), rect.getMaxY(), rect.getMinX(), rect.getMinY());
    }

    private boolean lineIntersectsLine(double x1, double y1, double x2, double y2,
                                       double x3, double y3, double x4, double y4) {
        double denom = (y4 - y3) * (x2 - x1) - (x4 - x3) * (y2 - y1);
        if (Math.abs(denom) < 0.0001) {
            return false;
        }

        double ua = ((x4 - x3) * (y1 - y3) - (y4 - y3) * (x1 - x3)) / denom;
        double ub = ((x2 - x1) * (y1 - y3) - (y2 - y1) * (x1 - x3)) / denom;

        return ua >= 0 && ua <= 1 && ub >= 0 && ub <= 1;
    }
}
