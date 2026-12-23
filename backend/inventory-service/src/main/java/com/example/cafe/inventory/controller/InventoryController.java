package com.example.cafe.inventory.controller;

import com.cafe.common.security.RequirePerm;
import com.cafe.common.web.AuthContext;
import com.cafe.common.web.PageResponse;
import com.example.cafe.inventory.dto.InventoryDtos.*;
import com.example.cafe.inventory.service.InventoryService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/inventory")
@RequirePerm("INVENTORY_MANAGE")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    // --- Ingredients ---

    @GetMapping("/ingredients")
    public List<IngredientDto> listIngredients(
            @RequestParam(name = "status", required = false) IngredientStatus status,
            @RequestParam(name = "q", required = false) String q
    ) {
        return inventoryService.listIngredients(status, q);
    }

    @GetMapping("/ingredients/{id}")
    public IngredientDto getIngredient(@PathVariable Long id) {
        return inventoryService.getIngredient(id);
    }

    @PostMapping("/ingredients")
    public ResponseEntity<IngredientDto> createIngredient(@Valid @RequestBody CreateIngredientRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(inventoryService.createIngredient(req));
    }

    @PutMapping("/ingredients/{id}")
    public IngredientDto updateIngredient(@PathVariable Long id,
                                          @Valid @RequestBody UpdateIngredientRequest req) {
        return inventoryService.updateIngredient(id, req);
    }

    @DeleteMapping("/ingredients/{id}")
    public ResponseEntity<Void> deleteIngredient(@PathVariable Long id) {
        inventoryService.deleteIngredient(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/ingredients/{id}/batches")
    public List<StockBatchDto> listBatches(@PathVariable Long id) {
        return inventoryService.listBatches(id);
    }

    // --- Suppliers ---

    @GetMapping("/suppliers")
    public List<SupplierDto> listSuppliers() {
        return inventoryService.listSuppliers();
    }

    @GetMapping("/suppliers/{id}")
    public SupplierDto getSupplier(@PathVariable Long id) {
        return inventoryService.getSupplier(id);
    }

    @PostMapping("/suppliers")
    public ResponseEntity<SupplierDto> createSupplier(@Valid @RequestBody SupplierRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(inventoryService.createSupplier(req));
    }

    @PutMapping("/suppliers/{id}")
    public SupplierDto updateSupplier(@PathVariable Long id,
                                      @Valid @RequestBody SupplierRequest req) {
        return inventoryService.updateSupplier(id, req);
    }

    // --- Receipts ---

    @GetMapping("/receipts")
    public List<StockReceiptDto> listReceipts() {
        return inventoryService.listReceipts();
    }

    @PostMapping("/receipts")
    public ResponseEntity<StockReceiptDto> createReceipt(@Valid @RequestBody CreateReceiptRequest req,
                                                         AuthContext auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(inventoryService.createReceipt(req, auth));
    }

    // --- Stocktakes ---

    @GetMapping("/stocktakes")
    public List<StocktakeDto> listStocktakes() {
        return inventoryService.listStocktakes();
    }

    @PostMapping("/stocktakes")
    public ResponseEntity<StocktakeDto> createStocktake(@Valid @RequestBody CreateStocktakeRequest req,
                                                        AuthContext auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(inventoryService.createStocktake(req, auth));
    }

    @PostMapping("/stocktakes/{id}/confirm")
    public StocktakeDto confirmStocktake(@PathVariable Long id, AuthContext auth) {
        return inventoryService.confirmStocktake(id, auth);
    }

    // --- Waste ---

    @PostMapping("/waste")
    public ResponseEntity<StockMovementDto> recordWaste(@Valid @RequestBody CreateWasteRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(inventoryService.recordWaste(req));
    }

    // --- Recipes ---

    @GetMapping("/recipes/{productId}")
    public RecipeDto getRecipe(@PathVariable Long productId) {
        return inventoryService.getRecipe(productId);
    }

    @PutMapping("/recipes/{productId}")
    public RecipeDto updateRecipe(@PathVariable Long productId,
                                  @Valid @RequestBody UpdateRecipeRequest req) {
        return inventoryService.upsertRecipe(productId, req);
    }

    // --- Movements ---

    @GetMapping("/movements")
    public PageResponse<StockMovementDto> listMovements(
            @RequestParam(name = "ingredientId", required = false) Long ingredientId,
            @RequestParam(name = "type", required = false) MovementType type,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size
    ) {
        return inventoryService.listMovements(ingredientId, type, from, to, page, size);
    }

    // --- Alerts ---

    @GetMapping("/alerts")
    public List<InventoryAlertDto> listAlerts(
            @RequestParam(name = "acknowledged", required = false) Boolean acknowledged
    ) {
        return inventoryService.listAlerts(acknowledged);
    }

    @PostMapping("/alerts/{id}/ack")
    public InventoryAlertDto acknowledgeAlert(@PathVariable Long id, AuthContext auth) {
        return inventoryService.acknowledgeAlert(id, auth);
    }

    // --- Variance ---

    @GetMapping("/variance")
    public List<VarianceRowDto> getVariance(
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return inventoryService.getVarianceReport(from, to);
    }
}
