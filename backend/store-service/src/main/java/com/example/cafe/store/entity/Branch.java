package com.example.cafe.store.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "branches")
public class Branch {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 255)
    private String address;

    @Column(nullable = false, length = 30)
    private String phone;

    @Column(nullable = false)
    private double lat;

    @Column(nullable = false)
    private double lng;

    @Column(name = "opening_hours_json", nullable = false, columnDefinition = "TEXT")
    private String openingHoursJson = "[]";

    @Column(name = "viet_qr_json", columnDefinition = "TEXT")
    private String vietQrJson;

    @Column(name = "shipping_json", nullable = false, columnDefinition = "TEXT")
    private String shippingJson = "{}";

    @Column(name = "pickup_json", nullable = false, columnDefinition = "TEXT")
    private String pickupJson = "{}";

    @Column(name = "accept_timeout_minutes", nullable = false)
    private int acceptTimeoutMinutes = 10;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PrePersist
    @PreUpdate
    void touch() { updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public double getLat() { return lat; }
    public void setLat(double lat) { this.lat = lat; }
    public double getLng() { return lng; }
    public void setLng(double lng) { this.lng = lng; }
    public String getOpeningHoursJson() { return openingHoursJson; }
    public void setOpeningHoursJson(String openingHoursJson) { this.openingHoursJson = openingHoursJson; }
    public String getVietQrJson() { return vietQrJson; }
    public void setVietQrJson(String vietQrJson) { this.vietQrJson = vietQrJson; }
    public String getShippingJson() { return shippingJson; }
    public void setShippingJson(String shippingJson) { this.shippingJson = shippingJson; }
    public String getPickupJson() { return pickupJson; }
    public void setPickupJson(String pickupJson) { this.pickupJson = pickupJson; }
    public int getAcceptTimeoutMinutes() { return acceptTimeoutMinutes; }
    public void setAcceptTimeoutMinutes(int acceptTimeoutMinutes) { this.acceptTimeoutMinutes = acceptTimeoutMinutes; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
