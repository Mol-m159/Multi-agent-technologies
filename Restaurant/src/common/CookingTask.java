package common;

import java.io.Serializable;
import java.util.UUID;

/**
 * Задача приготовления одного блюда.
 * Создаётся координатором при разбиении заказа на задачи.
 */
public class CookingTask implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String taskId;
    private final String orderId;
    private final Dish dish;
    private final int tableNumber;

    private RestaurantConstants.TaskState state =
            RestaurantConstants.TaskState.CREATED;

    public CookingTask(String orderId, Dish dish, int tableNumber) {
        this.taskId = UUID.randomUUID().toString();
        this.orderId = orderId;
        this.dish = dish;
        this.tableNumber = tableNumber;
    }

    public String getTaskId() { return taskId; }
    public String getOrderId() { return orderId; }
    public Dish getDish() { return dish; }
    public int getTableNumber() { return tableNumber; }

    public RestaurantConstants.TaskState getState() { return state; }
    public void setState(RestaurantConstants.TaskState state) { this.state = state; }

    /** Специализация исполнителя, нужная для этой задачи. */
    public String getRequiredServiceType() {
        switch (dish.getType()) {
            case DRINK: return "bartender";
            case HOT:   return "hot-cook";
            case COLD:  return "cold-cook";
            default:    return null;
        }
    }

    @Override
    public String toString() {
        return "CookingTask{" + taskId.substring(0, 8) +
                ", order=" + orderId.substring(0, 8) +
                ", dish=" + dish.getName() +
                ", type=" + dish.getType() + '}';
    }
}