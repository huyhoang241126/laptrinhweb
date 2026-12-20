package com.example.cafe.user.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "addresses")
public class AddressEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false) private Long userId;
    @Column(nullable = false) private String label;
    @Column(nullable = false) private String recipient;
    @Column(nullable = false) private String phone;
    @Column(nullable = false) private String line1;
    @Column(nullable = false) private String ward;
    @Column(nullable = false) private String district;
    @Column(nullable = false) private String city;
    @Column(nullable = false) private double lat;
    @Column(nullable = false) private double lng;
    @Column(name = "is_default", nullable = false) private boolean isDefault;

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long v) { userId = v; }
    public String getLabel() { return label; }
    public void setLabel(String v) { label = v; }
    public String getRecipient() { return recipient; }
    public void setRecipient(String v) { recipient = v; }
    public String getPhone() { return phone; }
    public void setPhone(String v) { phone = v; }
    public String getLine1() { return line1; }
    public void setLine1(String v) { line1 = v; }
    public String getWard() { return ward; }
    public void setWard(String v) { ward = v; }
    public String getDistrict() { return district; }
    public void setDistrict(String v) { district = v; }
    public String getCity() { return city; }
    public void setCity(String v) { city = v; }
    public double getLat() { return lat; }
    public void setLat(double v) { lat = v; }
    public double getLng() { return lng; }
    public void setLng(double v) { lng = v; }
    public boolean isDefault() { return isDefault; }
    public void setDefault(boolean v) { isDefault = v; }
}
