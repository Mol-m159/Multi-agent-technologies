package agents;

import common.*;
/**
 * Агент повара горячего цеха — готовит горячие блюда (HOT).
 */
public class HotKitchenAgent extends CookAgent {
    private static final long serialVersionUID = 1L;
    @Override
    protected Dish.DishType getDishType() {
        return Dish.DishType.HOT;
    }

    @Override
    protected String getServiceName() {
        return "hot-cook";
    }
}