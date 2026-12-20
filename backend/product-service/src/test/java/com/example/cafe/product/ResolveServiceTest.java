package com.example.cafe.product;

import com.example.cafe.product.dto.ProductDtos.*;
import com.example.cafe.product.entity.OptionGroup;
import com.example.cafe.product.entity.OptionItem;
import com.example.cafe.product.entity.Product;
import com.example.cafe.product.service.PriceCheckService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ResolveServiceTest {

    private Product caPheSua;
    private OptionGroup sizeGroup;
    private OptionGroup milkGroup;
    private OptionGroup toppingGroup;
    private OptionItem optM, optL, optOatMilk, optPearl;

    @BeforeEach
    void setUp() {
        caPheSua = new Product();
        caPheSua.setId(1L);
        caPheSua.setName("Cà phê sữa");
        caPheSua.setBasePrice(29000);
        caPheSua.setPrepSeconds(120);
        caPheSua.setActive(true);
        caPheSua.setManualAvailable(true);

        sizeGroup = group(1L, "SIZE", "Kích cỡ", "SINGLE", true, 1, 1);
        optM = option(1L, sizeGroup, "M", 0, true);
        optL = option(2L, sizeGroup, "L", 6000, true);
        sizeGroup.setOptions(List.of(optM, optL));

        milkGroup = group(4L, "MILK", "Loại sữa", "SINGLE", false, 0, 1);
        optOatMilk = option(12L, milkGroup, "Sữa yến mạch", 10000, true);
        milkGroup.setOptions(List.of(optOatMilk));

        toppingGroup = group(5L, "TOPPING", "Topping thêm", "MULTI", false, 0, 2);
        optPearl = option(13L, toppingGroup, "Trân châu", 8000, true);
        OptionItem optJelly = option(14L, toppingGroup, "Thạch cà phê", 8000, true);
        OptionItem optCheese = option(15L, toppingGroup, "Kem cheese", 12000, true);
        toppingGroup.setOptions(List.of(optPearl, optJelly, optCheese));
    }

    private OptionGroup group(long id, String code, String name, String type, boolean req, int min, int max) {
        OptionGroup g = new OptionGroup();
        g.setId(id);
        g.setCode(code);
        g.setName(name);
        g.setSelectionType(type);
        g.setRequired(req);
        g.setMinSelect(min);
        g.setMaxSelect(max);
        return g;
    }

    private OptionItem option(long id, OptionGroup g, String name, long extra, boolean avail) {
        OptionItem o = new OptionItem();
        o.setId(id);
        o.setGroup(g);
        o.setName(name);
        o.setExtraPrice(extra);
        o.setAvailable(avail);
        return o;
    }

    @Test
    void h52ExamplePriceCalculation() {
        // Cà phê sữa 29000 + L 6000 + Sữa yến mạch 10000 + Trân châu 8000 = 53000
        ResolveItem item = new ResolveItem(0, 1L, List.of(
                new OptionSelection(1L, List.of(2L)),
                new OptionSelection(4L, List.of(12L)),
                new OptionSelection(5L, List.of(13L))
        ));

        ResolveResponse res = PriceCheckService.evaluateResolve(
                List.of(item),
                Map.of(1L, caPheSua),
                Map.of(1L, List.of(sizeGroup, milkGroup, toppingGroup))
        );

        assertTrue(res.problems().isEmpty());
        assertEquals(1, res.lines().size());
        ResolvedLine line = res.lines().get(0);
        assertEquals(0, line.ref());
        assertEquals(1L, line.productId());
        assertEquals("Cà phê sữa", line.productName());
        assertEquals(29000L, line.basePrice());
        assertEquals(53000L, line.unitPrice());
        assertEquals(120, line.prepSeconds());
        assertEquals(3, line.chosen().size());
    }

    @Test
    void productNotFoundReportsNotFoundProblem() {
        ResolveItem item = new ResolveItem(1, 999L, List.of());

        ResolveResponse res = PriceCheckService.evaluateResolve(
                List.of(item),
                Map.of(1L, caPheSua),
                Map.of(1L, List.of(sizeGroup))
        );

        assertTrue(res.lines().isEmpty());
        assertEquals(1, res.problems().size());
        ResolveProblem prob = res.problems().get(0);
        assertEquals(1, prob.ref());
        assertEquals("NOT_FOUND", prob.code());
        assertEquals(999L, prob.productId());
        assertTrue(prob.optionIds().isEmpty());
    }

    @Test
    void productUnavailableReportsProductUnavailableProblem() {
        caPheSua.setManualAvailable(false);
        ResolveItem item = new ResolveItem(2, 1L, List.of(
                new OptionSelection(1L, List.of(1L))
        ));

        ResolveResponse res = PriceCheckService.evaluateResolve(
                List.of(item),
                Map.of(1L, caPheSua),
                Map.of(1L, List.of(sizeGroup))
        );

        assertEquals(1, res.lines().size());
        assertEquals(1, res.problems().size());
        ResolveProblem prob = res.problems().get(0);
        assertEquals(2, prob.ref());
        assertEquals("PRODUCT_UNAVAILABLE", prob.code());
        assertEquals(1L, prob.productId());
    }

    @Test
    void optionUnavailableReportsOptionUnavailableWithOptionIds() {
        optPearl.setAvailable(false);
        ResolveItem item = new ResolveItem(3, 1L, List.of(
                new OptionSelection(1L, List.of(1L)),
                new OptionSelection(5L, List.of(13L))
        ));

        ResolveResponse res = PriceCheckService.evaluateResolve(
                List.of(item),
                Map.of(1L, caPheSua),
                Map.of(1L, List.of(sizeGroup, toppingGroup))
        );

        assertEquals(1, res.lines().size());
        assertEquals(1, res.problems().size());
        ResolveProblem prob = res.problems().get(0);
        assertEquals(3, prob.ref());
        assertEquals("OPTION_UNAVAILABLE", prob.code());
        assertEquals(1L, prob.productId());
        assertEquals(List.of(13L), prob.optionIds());
    }

    @Test
    void optionInvalidMissingRequiredOrExceedMaxOrWrongGroup() {
        // Missing required SIZE
        ResolveItem missingReq = new ResolveItem(0, 1L, List.of());
        // Exceed maxSelect=2 on TOPPING
        ResolveItem exceedMax = new ResolveItem(1, 1L, List.of(
                new OptionSelection(1L, List.of(1L)),
                new OptionSelection(5L, List.of(13L, 14L, 15L))
        ));
        // Wrong groupId not attached to product
        ResolveItem wrongGroup = new ResolveItem(2, 1L, List.of(
                new OptionSelection(1L, List.of(1L)),
                new OptionSelection(99L, List.of(777L))
        ));
        // OptionId not in group
        ResolveItem wrongOption = new ResolveItem(3, 1L, List.of(
                new OptionSelection(1L, List.of(888L))
        ));

        ResolveResponse res = PriceCheckService.evaluateResolve(
                List.of(missingReq, exceedMax, wrongGroup, wrongOption),
                Map.of(1L, caPheSua),
                Map.of(1L, List.of(sizeGroup, toppingGroup))
        );

        assertTrue(res.lines().isEmpty());
        assertEquals(4, res.problems().size());
        assertTrue(res.problems().stream().allMatch(p -> "OPTION_INVALID".equals(p.code())));
        assertEquals(List.of(888L), res.problems().get(3).optionIds());
    }
}
