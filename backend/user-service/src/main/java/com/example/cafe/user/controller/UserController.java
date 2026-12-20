package com.example.cafe.user.controller;

import com.cafe.common.error.ApiException;
import com.cafe.common.security.Authenticated;
import com.cafe.common.security.RequirePerm;
import com.cafe.common.security.RequireRole;
import com.cafe.common.web.AuthContext;
import com.example.cafe.user.dto.Dtos.*;
import com.example.cafe.user.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class UserController {
    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    @Authenticated
    @GetMapping("/api/users/me")
    public UserProfile getMe(AuthContext user) {
        requireNotGuest(user);
        return users.getProfile(user.userId());
    }

    @Authenticated
    @PutMapping("/api/users/me")
    public UserProfile updateMe(AuthContext user, @Valid @RequestBody UpdateProfileRequest req) {
        requireNotGuest(user);
        return users.updateProfile(user.userId(), req);
    }

    @Authenticated
    @PutMapping("/api/users/me/password")
    public ResponseEntity<Void> changePassword(AuthContext user, @Valid @RequestBody ChangePasswordRequest req) {
        requireNotGuest(user);
        users.changePassword(user.userId(), req);
        return ResponseEntity.noContent().build();
    }

    @RequireRole("CUSTOMER")
    @GetMapping("/api/users/me/addresses")
    public List<Address> listAddresses(AuthContext user) {
        return users.listAddresses(user.userId());
    }

    @RequireRole("CUSTOMER")
    @PostMapping("/api/users/me/addresses")
    public ResponseEntity<Address> createAddress(AuthContext user, @Valid @RequestBody AddressInput req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(users.createAddress(user.userId(), req));
    }

    @RequireRole("CUSTOMER")
    @PutMapping("/api/users/me/addresses/{id}")
    public Address updateAddress(AuthContext user, @PathVariable long id, @Valid @RequestBody AddressInput req) {
        return users.updateAddress(user.userId(), id, req);
    }

    @RequireRole("CUSTOMER")
    @DeleteMapping("/api/users/me/addresses/{id}")
    public ResponseEntity<Void> deleteAddress(AuthContext user, @PathVariable long id) {
        users.deleteAddress(user.userId(), id);
        return ResponseEntity.noContent().build();
    }

    @RequireRole("CUSTOMER")
    @PutMapping("/api/users/me/addresses/{id}/default")
    public Address setDefaultAddress(AuthContext user, @PathVariable long id) {
        return users.setDefaultAddress(user.userId(), id);
    }

    @RequirePerm("ORDER_POS_CREATE")
    @GetMapping("/api/staff/customers/lookup")
    public CustomerLookup lookupCustomer(@RequestParam String phone) {
        return users.lookupByPhone(phone);
    }

    private void requireNotGuest(AuthContext user) {
        user.requireAuthenticated();
        if (user.isGuest()) {
            throw ApiException.forbidden("Khách vãng lai không thể thực hiện thao tác này");
        }
    }
}
