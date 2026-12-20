package com.example.cafe.user.service;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
import com.example.cafe.user.dto.Dtos.*;
import com.example.cafe.user.entity.AddressEntity;
import com.example.cafe.user.entity.UserEntity;
import com.example.cafe.user.event.UserEventPublisher;
import com.example.cafe.user.repository.AddressRepository;
import com.example.cafe.user.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

@Service
public class UserService {
    private static final Set<String> VALID_DIETARY = Set.of("LOW_SUGAR", "CAFFEINE_FREE", "VEGAN", "DAIRY_FREE");

    private final UserRepository users;
    private final AddressRepository addresses;
    private final PasswordEncoder encoder;
    private final UserEventPublisher events;

    public UserService(UserRepository users, AddressRepository addresses, PasswordEncoder encoder, UserEventPublisher events) {
        this.users = users;
        this.addresses = addresses;
        this.encoder = encoder;
        this.events = events;
    }

    public UserProfile getProfile(long userId) {
        UserEntity u = users.findById(userId).orElseThrow(ApiException::notFound);
        return toProfile(u);
    }

    @Transactional
    public UserProfile updateProfile(long userId, UpdateProfileRequest req) {
        UserEntity u = users.findById(userId).orElseThrow(ApiException::notFound);
        u.setFullName(req.fullName().trim());
        if (req.phone() != null && !req.phone().isBlank()) {
            String phone = req.phone().trim();
            if (!phone.equals(u.getPhone()) && users.existsByPhone(phone)) {
                throw new ApiException(ErrorCode.PHONE_TAKEN, "Số điện thoại đã được sử dụng");
            }
            u.setPhone(phone);
        }
        u.setBirthday(req.birthday());
        if (req.dietaryPrefs() != null) {
            for (String tag : req.dietaryPrefs()) {
                if (!VALID_DIETARY.contains(tag)) {
                    throw ApiException.validation("Sở thích ăn uống không hợp lệ: " + tag);
                }
            }
            u.setDietaryPrefs(String.join(",", req.dietaryPrefs()));
        }
        UserEntity saved = users.save(u);
        events.publishUserUpdated(saved);
        return toProfile(saved);
    }

    @Transactional
    public void changePassword(long userId, ChangePasswordRequest req) {
        UserEntity u = users.findById(userId).orElseThrow(ApiException::notFound);
        if (!encoder.matches(req.oldPassword(), u.getPasswordHash())) {
            throw new ApiException(ErrorCode.BAD_CREDENTIALS, "Mật khẩu hiện tại không đúng");
        }
        u.setPasswordHash(encoder.encode(req.newPassword()));
        users.save(u);
    }

    public List<Address> listAddresses(long userId) {
        return addresses.findByUserIdOrderByIdAsc(userId).stream().map(this::toAddress).toList();
    }

    @Transactional
    public Address createAddress(long userId, AddressInput in) {
        List<AddressEntity> existing = addresses.findByUserIdOrderByIdAsc(userId);
        boolean makeDefault = existing.isEmpty() || Boolean.TRUE.equals(in.isDefault());
        if (makeDefault) {
            for (AddressEntity e : existing) {
                if (e.isDefault()) {
                    e.setDefault(false);
                    addresses.save(e);
                }
            }
        }
        AddressEntity a = new AddressEntity();
        a.setUserId(userId);
        applyAddress(a, in);
        a.setDefault(makeDefault);
        return toAddress(addresses.save(a));
    }

    @Transactional
    public Address updateAddress(long userId, long addressId, AddressInput in) {
        AddressEntity a = addresses.findByIdAndUserId(addressId, userId).orElseThrow(ApiException::notFound);
        applyAddress(a, in);
        if (Boolean.TRUE.equals(in.isDefault())) {
            clearDefaults(userId, addressId);
            a.setDefault(true);
        }
        return toAddress(addresses.save(a));
    }

    @Transactional
    public void deleteAddress(long userId, long addressId) {
        AddressEntity a = addresses.findByIdAndUserId(addressId, userId).orElseThrow(ApiException::notFound);
        boolean wasDefault = a.isDefault();
        addresses.delete(a);
        if (wasDefault) {
            List<AddressEntity> rest = addresses.findByUserIdOrderByIdAsc(userId);
            if (!rest.isEmpty()) {
                rest.get(0).setDefault(true);
                addresses.save(rest.get(0));
            }
        }
    }

    @Transactional
    public Address setDefaultAddress(long userId, long addressId) {
        AddressEntity a = addresses.findByIdAndUserId(addressId, userId).orElseThrow(ApiException::notFound);
        clearDefaults(userId, addressId);
        a.setDefault(true);
        return toAddress(addresses.save(a));
    }

    public CustomerLookup lookupByPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            throw ApiException.validation("Thiếu số điện thoại");
        }
        UserEntity u = users.findByPhone(phone.trim())
                .filter(x -> "CUSTOMER".equals(x.getRole()))
                .orElseThrow(ApiException::notFound);
        return new CustomerLookup(u.getId(), u.getFullName(), u.getPhone(), u.getTier(), u.getPoints());
    }

    private void clearDefaults(long userId, long exceptId) {
        for (AddressEntity e : addresses.findByUserIdOrderByIdAsc(userId)) {
            if (!e.getId().equals(exceptId) && e.isDefault()) {
                e.setDefault(false);
                addresses.save(e);
            }
        }
    }

    private void applyAddress(AddressEntity a, AddressInput in) {
        a.setLabel(in.label().trim());
        a.setRecipient(in.recipient().trim());
        a.setPhone(in.phone().trim());
        a.setLine1(in.line1().trim());
        a.setWard(in.ward().trim());
        a.setDistrict(in.district().trim());
        a.setCity(in.city().trim());
        a.setLat(in.lat());
        a.setLng(in.lng());
    }

    private UserProfile toProfile(UserEntity u) {
        List<String> prefs = u.getDietaryPrefs() == null || u.getDietaryPrefs().isBlank()
                ? List.of()
                : Arrays.stream(u.getDietaryPrefs().split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return new UserProfile(u.getId(), u.getFullName(), u.getEmail(), u.getPhone(),
                u.getBirthday(), prefs, u.getTier(), u.getPoints());
    }

    private Address toAddress(AddressEntity a) {
        return new Address(a.getId(), a.getLabel(), a.getRecipient(), a.getPhone(),
                a.getLine1(), a.getWard(), a.getDistrict(), a.getCity(),
                a.getLat(), a.getLng(), a.isDefault());
    }
}
