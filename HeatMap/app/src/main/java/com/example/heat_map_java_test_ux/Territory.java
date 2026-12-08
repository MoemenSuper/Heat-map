
package com.example.heat_map_java_test_ux;

import java.util.List;

public class Territory {
    public String userId;
    public String userEmail;

    // The outer boundary of this territory polygon.
    public List<MyLatLng> points;

    // Optional interior boundaries. Each list represents one hole.
    // Older Firebase records do not contain this field, so it can be null.
    public List<List<MyLatLng>> holes;

    public double area;
    public long timestamp;

    // Required by Firebase when converting snapshots into Territory objects.
    public Territory() {
    }

    // Keeps existing code compatible with the original constructor.
    public Territory(String userId, String userEmail, List<MyLatLng> points,
            double area, long timestamp) {
        this(userId, userEmail, points, null, area, timestamp);
    }

    // Constructor for polygons that contain holes.
    public Territory(String userId, String userEmail, List<MyLatLng> points,
            List<List<MyLatLng>> holes, double area, long timestamp) {
        this.userId = userId;
        this.userEmail = userEmail;
        this.points = points;
        this.holes = holes;
        this.area = area;
        this.timestamp = timestamp;
    }

    public static class MyLatLng {
        public double latitude;
        public double longitude;

        public MyLatLng() {
        }

        public MyLatLng(double latitude, double longitude) {
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }
}
