package com.example.cafe.user.dto;

import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;

/** DTO theo frontend/src/types/api.ts (H3). */
public final class Dtos {
    private Dtos() {}

    public record AuthTokens(String accessToken, String refreshToken, long expiresIn) {}
    public record AuthUser(long id, String fullName, String email, String phone, String role, List<String> perms,
                           long branchId, Long tableId, String sessionId) {}
    public record AuthResponse(AuthTokens tokens, AuthUser user) {}
    public record UserProfile(long id, String fullName, String email, String phone, LocalDate birthday,
                              List<String> dietaryPrefs, String tier, Integer points) {}
    public record Address(long id, String label, String recipient, String phone, String line1, String ward,
                          String district, String city, double lat, double lng, boolean isDefault) {}
    public record StaffAccount(long id, String fullName, String email, String phone, String role, boolean active,
                               Long hourlyRate, String createdAt) {}
    public record RolePermissions(String role, List<String> permissions) {}
    public record PermissionInfo(String code, String description) {}
    public record ApprovalCode(String code, String purpose, long orderId, String expiresAt) {}
    public record CustomerLookup(long id, String fullName, String phone, String tier, Integer points) {}

    public static final String PW_MSG = "Mật khẩu tối thiểu 8 ký tự, gồm chữ và số";
    public static final String PW_REGEX = "^(?=.*[A-Za-z])(?=.*\\d).{8,}$";
    public static final String PHONE_REGEX = "^(\\+?84|0)\\d{9,10}$";

    public record RegisterRequest(@NotBlank @Size(max = 100) String fullName, @NotBlank @Email @Size(max = 150) String email,
                                  @NotBlank @Pattern(regexp = PHONE_REGEX, message = "Số điện thoại không hợp lệ") String phone,
                                  @NotBlank @Pattern(regexp = PW_REGEX, message = PW_MSG) String password) {}
    public record LoginRequest(@NotBlank String identifier, @NotBlank String password) {}
    public record GuestRequest(@NotBlank String tableToken) {}
    public record RefreshRequest(@NotBlank String refreshToken) {}
    public record LogoutRequest(String refreshToken) {}
    public record UpdateProfileRequest(@NotBlank @Size(max = 100) String fullName,
                                       @Pattern(regexp = PHONE_REGEX, message = "Số điện thoại không hợp lệ") String phone,
                                       LocalDate birthday, List<String> dietaryPrefs) {}
    public record ChangePasswordRequest(@NotBlank String oldPassword,
                                        @NotBlank @Pattern(regexp = PW_REGEX, message = PW_MSG) String newPassword) {}
    public record AddressInput(@NotBlank String label, @NotBlank String recipient,
                               @NotBlank @Pattern(regexp = PHONE_REGEX, message = "Số điện thoại không hợp lệ") String phone,
                               @NotBlank String line1, @NotBlank String ward, @NotBlank String district, @NotBlank String city,
                               @NotNull Double lat, @NotNull Double lng, Boolean isDefault) {}
    public record StaffCreateRequest(@NotBlank @Size(max = 100) String fullName, @NotBlank @Email String email,
                                     @Pattern(regexp = PHONE_REGEX, message = "Số điện thoại không hợp lệ") String phone,
                                     @NotBlank @Pattern(regexp = PW_REGEX, message = PW_MSG) String password,
                                     @NotBlank String role, @PositiveOrZero Long hourlyRate) {}
    public record StaffUpdateRequest(@Size(max = 100) String fullName,
                                     @Pattern(regexp = PHONE_REGEX, message = "Số điện thoại không hợp lệ") String phone,
                                     String role, Boolean active, @PositiveOrZero Long hourlyRate,
                                     @Pattern(regexp = PW_REGEX, message = PW_MSG) String password) {}
    public record RolePermissionsRequest(@NotNull List<String> permissions) {}
    public record ApprovalRequest(@NotBlank String purpose, @NotNull Long orderId) {}
    public record ApprovalVerifyRequest(@NotBlank String code, @NotBlank String purpose, @NotNull Long orderId) {}
}
