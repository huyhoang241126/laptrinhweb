package com.example.cafe.product;

import com.cafe.common.error.ApiException;
import com.cafe.common.error.ErrorCode;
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

class PriceCheckServiceTest {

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
        // Cà phê sữa 29.000 + L 6.000 + Sữa yến mạch 10.000 + Trân châu 8.000 = 53.000 x 2 = 106.000
        CartLineInput line = new CartLineInput(1L, 2, List.of(
                new OptionSelection(1L, List.of(2L)),
                new OptionSelection(4L, List.of(12L)),
                new OptionSelection(5L, List.of(13L))
        ), "Ít đá");

        List<CheckedLine> checked = PriceCheckService.evaluate(
                List.of(line),
                Map.of(1L, caPheSua),
                Map.of(1L, List.of(sizeGroup, milkGroup, toppingGroup)),
                true
        );

        assertEquals(1, checked.size());
        CheckedLine c = checked.get(0);
        assertEquals(53000L, c.unitPrice());
        assertEquals(106000L, c.lineTotal());
        assertTrue(c.available());
        assertNull(c.issue());
        assertEquals(3, c.chosen().size());
    }

    @Test
    void missingRequiredOptionThrows422OptionInvalid() {
        CartLineInput line = new CartLineInput(1L, 1, List.of(), null);
        ApiException ex = assertThrows(ApiException.class, () -> PriceCheckService.evaluate(
                List.of(line),
                Map.of(1L, caPheSua),
                Map.of(1L, List.of(sizeGroup, milkGroup, toppingGroup)),
                true
        ));
        assertEquals(422, ex.getStatus());
        assertEquals(ErrorCode.OPTION_INVALID, ex.getCode());
    }

    @Test
    void exceedMaxSelectThrows422OptionInvalid() {
        CartLineInput line = new CartLineInput(1L, 1, List.of(
                new OptionSelection(1L, List.of(1L)),
                new OptionSelection(5L, List.of(13L, 14L, 15L)) // maxSelect=2
        ), null);
        ApiException ex = assertThrows(ApiException.class, () -> PriceCheckService.evaluate(
                List.of(line),
                Map.of(1L, caPheSua),
                Map.of(1L, List.of(sizeGroup, milkGroup, toppingGroup)),
                true
        ));
        assertEquals(422, ex.getStatus());
        assertEquals(ErrorCode.OPTION_INVALID, ex.getCode());
    }

    @Test
    void unavailableOptionStrictVsNonStrict() {
        optPearl.setAvailable(false);
        CartLineInput line = new CartLineInput(1L, 1, List.of(
                new OptionSelection(1L, List.of(1L)),
                new OptionSelection(5L, List.of(13L))
        ), null);

        ApiException ex = assertThrows(ApiException.class, () -> PriceCheckService.evaluate(
                List.of(line),
                Map.of(1L, caPheSua),
                Map.of(1L, List.of(sizeGroup, milkGroup, toppingGroup)),
                true
        ));
        assertEquals(409, ex.getStatus());
        assertEquals(ErrorCode.OPTION_UNAVAILABLE, ex.getCode());
        assertEquals(List.of(13L), ex.getDetails().get("optionIds"));

        // Non-strict returns issue for cart UI
        List<CheckedLine> cartChecked = PriceCheckService.evaluate(
                List.of(line),
                Map.of(1L, caPheSua),
                Map.of(1L, List.of(sizeGroup, milkGroup, toppingGroup)),
                false
        );
        assertFalse(cartChecked.get(0).available());
        assertEquals("OPTION_UNAVAILABLE", cartChecked.get(0).issue());
    }

    @Test
    void unavailableProductStrictThrows409WithProductIds() {
        caPheSua.setManualAvailable(false);
        CartLineInput line = new CartLineInput(1L, 1, List.of(
                new OptionSelection(1L, List.of(1L))
        ), null);

        ApiException ex = assertThrows(ApiException.class, () -> PriceCheckService.evaluate(
                List.of(line),
                Map.of(1L, caPheSua),
                Map.of(1L, List.of(sizeGroup)),
                true
        ));
        assertEquals(409, ex.getStatus());
        assertEquals(ErrorCode.PRODUCT_UNAVAILABLE, ex.getCode());
        assertEquals(List.of(1L), ex.getDetails().get("productIds"));
    }
}
