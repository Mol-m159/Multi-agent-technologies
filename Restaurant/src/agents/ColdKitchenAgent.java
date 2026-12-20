package agents;

import common.*;
/**
 * Агент повара холодного цеха — готовит холодные блюда (COLD).
 */
public class ColdKitchenAgent extends CookAgent {
    private static final long serialVersionUID = 1L;
    @Override
    protected Dish.DishType getDishType() {
        return Dish.DishType.COLD;
    }

    @Override
    protected String getServiceName() {
        return "cold-cook";
    }
}