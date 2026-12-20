package agents;

import common.*;
/**
 * Агент бармена — готовит напитки (DRINK).
 */
public class BartenderAgent extends CookAgent {
    private static final long serialVersionUID = 1L;
    @Override
    protected Dish.DishType getDishType() {
        return Dish.DishType.DRINK;
    }

    @Override
    protected String getServiceName() {
        return "bartender";
    }
}