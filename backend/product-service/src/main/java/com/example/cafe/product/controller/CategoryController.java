package com.example.cafe.product.controller;

import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.AuthContext;
import com.example.cafe.product.dto.ProductDtos.CategoryDto;
import com.example.cafe.product.dto.ProductDtos.CategoryInput;
import com.example.cafe.product.service.CategoryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {
    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    public List<CategoryDto> list(@RequestParam(defaultValue = "false") boolean includeInactive, AuthContext auth) {
        if (includeInactive) {
            auth.requirePerm("MENU_MANAGE");
        }
        return categoryService.list(includeInactive);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("MENU_MANAGE")
    public CategoryDto create(@Valid @RequestBody CategoryInput input) {
        return categoryService.create(input);
    }

    @PutMapping("/{id}")
    @RequirePerm("MENU_MANAGE")
    public CategoryDto update(@PathVariable Long id, @Valid @RequestBody CategoryInput input) {
        return categoryService.update(id, input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("MENU_MANAGE")
    public void delete(@PathVariable Long id) {
        categoryService.delete(id);
    }
}
