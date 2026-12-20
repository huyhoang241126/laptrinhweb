package com.example.cafe.product;

import com.example.cafe.product.dto.ProductDtos.ProductQueryRequest;
import com.example.cafe.product.dto.ProductDtos.ProductSummaryDto;
import com.example.cafe.product.entity.OptionGroup;
import com.example.cafe.product.entity.OptionItem;
import com.example.cafe.product.entity.Product;
import com.example.cafe.product.service.ImageStorageService;
import com.example.cafe.product.service.ProductService;
import com.example.cafe.product.util.TextNormalizer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ProductServiceTest {

    private Product product(long id, String name, long categoryId, long basePrice, String dietary, String flavor,
                            double rating, boolean active, boolean manualAvail) {
        Product p = new Product();
        p.setId(id);
        p.setName(name);
        p.setNameSearch(TextNormalizer.normalize(name));
        p.setSlug(TextNormalizer.slugify(name));
        p.setShortDescription("Mô tả " + name);
        p.setCategoryId(categoryId);
        p.setBasePrice(basePrice);
        p.setDietaryTags(dietary);
        p.setFlavorTags(flavor);
        p.setRatingAvg(rating);
        p.setRatingCount(10);
        p.setActive(active);
        p.setManualAvailable(manualAvail);
        return p;
    }

    @Test
    void searchVietnameseAccentInsensitiveIncludingDStrokeAndAvailableFirst() {
        Product p1 = product(1, "Cà phê sữa", 1, 29000, "", "STRONG,SWEET,MILKY", 4.9, true, true);
        Product p2 = product(2, "Cà phê đen đá", 1, 25000, "VEGAN,DAIRY_FREE", "STRONG", 4.8, true, true);
        Product p3 = product(3, "Đá xay việt quất", 3, 55000, "CAFFEINE_FREE", "FRUITY,SWEET", 4.5, true, false);
        Product p4 = product(4, "Cà phê ẩn", 1, 20000, "", "STRONG", 5.0, false, true);

        assertEquals("da xay viet quat", TextNormalizer.normalize("Đá xay việt quất"));
        assertEquals("ca phe den da", TextNormalizer.normalize("Cà phê đen đá"));

        // Tìm không dấu "ca phe" -> bỏ qua p4 (active=false), trả p1, p2
        List<ProductSummaryDto> res = ProductService.filterAndSort(
                List.of(p1, p2, p3, p4), Map.of(),
                null, "Ca Phe", null, null, List.of(), List.of(), false, "price,asc"
        );
        assertEquals(2, res.size());
        assertEquals(2L, res.get(0).id()); // 25000
        assertEquals(1L, res.get(1).id()); // 29000

        // Tìm chữ "đá" / "Đá" bằng "da"
        List<ProductSummaryDto> daRes = ProductService.filterAndSort(
                List.of(p1, p2, p3), Map.of(),
                null, "da", null, null, List.of(), List.of(), false, "price,desc"
        );
        assertEquals(2, daRes.size());
        assertEquals(2L, daRes.get(0).id()); // available=true lên trước dù giá thấp hơn p3 (available=false)
        assertEquals(3L, daRes.get(1).id());
        assertFalse(daRes.get(1).available());
        assertEquals("MANUAL", daRes.get(1).unavailableReason());
    }

    @Test
    void filterAndTagsAndFlavors() {
        Product p1 = product(1, "Cà phê sữa", 1, 29000, "", "STRONG,SWEET,MILKY", 4.9, true, true);
        Product p2 = product(2, "Cà phê đen đá", 1, 25000, "VEGAN,DAIRY_FREE,LOW_SUGAR", "STRONG", 4.8, true, true);
        Product p3 = product(3, "Trà đào cam sả", 2, 45000, "VEGAN,DAIRY_FREE", "FRUITY,REFRESHING,SWEET", 4.8, true, true);

        // Lọc AND theo dietary tags
        List<ProductSummaryDto> tagRes = ProductService.filterAndSort(
                List.of(p1, p2, p3), Map.of(),
                null, null, null, null, List.of("VEGAN", "LOW_SUGAR"), List.of(), false, null
        );
        assertEquals(1, tagRes.size());
        assertEquals(2L, tagRes.get(0).id());

        // Lọc AND theo flavors
        List<ProductSummaryDto> flavorRes = ProductService.filterAndSort(
                List.of(p1, p2, p3), Map.of(),
                null, null, null, null, List.of(), List.of("STRONG", "MILKY"), false, null
        );
        assertEquals(1, flavorRes.size());
        assertEquals(1L, flavorRes.get(0).id());

        // Lọc kết hợp cả tags và flavors
        List<ProductSummaryDto> bothRes = ProductService.filterAndSort(
                List.of(p1, p2, p3), Map.of(),
                null, null, null, null, List.of("VEGAN", "DAIRY_FREE"), List.of("FRUITY", "REFRESHING"), false, null
        );
        assertEquals(1, bothRes.size());
        assertEquals(3L, bothRes.get(0).id());
    }

    @Test
    void requiredOptionGroupAllUnavailableMarksProductOutOfStock() {
        Product p = product(1, "Cà phê sữa", 1, 29000, "", "STRONG", 4.9, true, true);
        OptionGroup sizeGroup = new OptionGroup();
        sizeGroup.setId(1L);
        sizeGroup.setRequired(true);
        OptionItem m = new OptionItem();
        m.setId(1L);
        m.setAvailable(false);
        OptionItem l = new OptionItem();
        l.setId(2L);
        l.setAvailable(false);
        sizeGroup.setOptions(List.of(m, l));

        ProductService.Availability avail = ProductService.computeAvailability(p, List.of(sizeGroup));
        assertFalse(avail.available());
        assertEquals("OUT_OF_STOCK", avail.unavailableReason());

        // Nếu có ít nhất 1 lựa chọn còn hàng trong nhóm bắt buộc -> available=true
        l.setAvailable(true);
        ProductService.Availability availAfter = ProductService.computeAvailability(p, List.of(sizeGroup));
        assertTrue(availAfter.available());
        assertNull(availAfter.unavailableReason());
    }

    @Test
    void quizQueryFiltersByDietaryAndCaffeineAndScoresFlavors() {
        Product p1 = product(1, "Cà phê đen đá", 1, 25000, "VEGAN,DAIRY_FREE", "STRONG", 4.8, true, true);
        p1.setCaffeineMg(110);
        Product p2 = product(2, "Nước ép cam tươi", 5, 45000, "VEGAN,DAIRY_FREE,CAFFEINE_FREE", "FRUITY,REFRESHING", 4.8, true, true);
        p2.setCaffeineMg(0);

        List<ProductSummaryDto> res = ProductService.queryForQuizPure(
                List.of(p1, p2),
                Map.of(),
                new ProductQueryRequest(List.of("FRUITY"), List.of("VEGAN"), "NONE", "LOW", "NONE", 5)
        );
        assertEquals(1, res.size());
        assertEquals(2L, res.get(0).id());
    }

    @Test
    void detectImageMagicBytes() {
        byte[] jpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        byte[] png = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
        byte[] webp = new byte[]{'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};
        byte[] text = "hello world!!".getBytes();

        assertEquals("jpg", ImageStorageService.detectImageExtension(jpeg));
        assertEquals("png", ImageStorageService.detectImageExtension(png));
        assertEquals("webp", ImageStorageService.detectImageExtension(webp));
        assertNull(ImageStorageService.detectImageExtension(text));
    }
}
