package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class MarketSortTest {

    private static SingleProductModel p(String name, int level, double afit, boolean seasonalOnSale) throws Exception {
        SingleProductModel m = new SingleProductModel(new JSONObject()
                .put("_id", name).put("name", name).put("level", level), null);
        m.priceAFIT = afit;
        m.specialevent = seasonalOnSale;
        m.onSale = true;
        return m;
    }

    private static String order(List<SingleProductModel> list, int mode) {
        List<SingleProductModel> l = new ArrayList<>(list);
        Collections.sort(l, SingleProductModel.sortBy(mode));
        StringBuilder sb = new StringBuilder();
        for (SingleProductModel m : l) sb.append(m.name).append(' ');
        return sb.toString().trim();
    }

    @Test
    public void seasonalOnSaleGadgetsComeFirstByDefault() throws Exception {
        List<SingleProductModel> list = Arrays.asList(
                p("Bottle", 1, 20, false), p("Skis", 1, 70, true), p("Hat", 2, 40, false), p("Chimney", 1, 50, true));
        assertEquals("Chimney Skis Bottle Hat", order(list, SingleProductModel.SORT_SEASONAL));
    }

    @Test
    public void seasonalItemOffSaleIsNotPromoted() throws Exception {
        SingleProductModel ended = p("Tree", 1, 10, true);
        ended.onSale = false;                                // owned copy kept after the sale
        List<SingleProductModel> list = Arrays.asList(p("Bag", 1, 5, false), ended, p("Skis", 1, 70, true));
        assertEquals("Skis Bag Tree", order(list, SingleProductModel.SORT_SEASONAL));
    }

    @Test
    public void priceAndNameOrders() throws Exception {
        List<SingleProductModel> list = Arrays.asList(
                p("bottle", 1, 20, false), p("Skis", 1, 70, true), p("Hat", 2, 40, false));
        assertEquals("bottle Hat Skis", order(list, SingleProductModel.SORT_PRICE_LOW));
        assertEquals("Skis Hat bottle", order(list, SingleProductModel.SORT_PRICE_HIGH));
        assertEquals("bottle Hat Skis", order(list, SingleProductModel.SORT_NAME));
    }
}
