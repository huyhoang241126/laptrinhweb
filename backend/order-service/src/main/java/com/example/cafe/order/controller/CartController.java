package com.example.cafe.order.controller;

import com.cafe.common.security.RequireRole;
import com.cafe.common.web.AuthContext;
import com.example.cafe.order.dto.CartDtos.Cart;
import com.example.cafe.order.dto.CartDtos.CartLineInput;
import com.example.cafe.order.dto.CartDtos.UpdateCartLineRequest;
import com.example.cafe.order.service.CartService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cart")
@RequireRole({"CUSTOMER", "GUEST"})
public class CartController {
    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public Cart getCart(AuthContext user) {
        return cartService.getCart(user);
    }

    @DeleteMapping
    public Cart clearCart(AuthContext user) {
        return cartService.clearCart(user);
    }

    @PostMapping("/items")
    public Cart addItem(AuthContext user, @Valid @RequestBody CartLineInput input) {
        return cartService.addItem(user, input);
    }

    @PutMapping("/items/{itemKey}")
    public Cart updateItem(AuthContext user, @PathVariable String itemKey,
                           @Valid @RequestBody UpdateCartLineRequest req) {
        return cartService.updateItem(user, itemKey, req);
    }

    @DeleteMapping("/items/{itemKey}")
    public Cart removeItem(AuthContext user, @PathVariable String itemKey) {
        return cartService.removeItem(user, itemKey);
    }
}
