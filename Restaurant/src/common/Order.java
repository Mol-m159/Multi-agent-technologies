package common;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Заказ клиента: набор позиций меню и метаданные для корреляции сообщений.
 * Сериализуется, чтобы передаваться в ACL-сообщениях (content object).
 */
public class Order implements Serializable {

    private static final long serialVersionUID = 1L;
    private final String orderId;                               // Уникальный идентификатор заказа (conversation-id).
    private final String clientAgentName;                       // Имя агента-клиента, оформившего заказ
    private final String waiterAgentName;                       // Имя агента-клиента, оформившего заказ (для обратной связи)
    private final int tableNumber;                              // Номер столика, за которым сидит клиент.
    private final List<Dish> items = new ArrayList<>();         // Позиции заказа.
    private RestaurantConstants.OrderState state =              // Состояние заказа.
            RestaurantConstants.OrderState.CREATED;
    private long createdAtModelMinutes;                         // Момент создания заказа в модельных минутах (для статистики).
    private long readyAtModelMinutes = -1;                      // Момент готовности заказа в модельных минутах.
    private long deliveredAtModelMinutes = -1;                  // Момент доставки заказа в модельных минутах.

    public Order(String clientAgentName,String  waiterAgentName, int tableNumber) {
        this.orderId = UUID.randomUUID().toString();
        this.clientAgentName = clientAgentName;
        this.waiterAgentName = waiterAgentName;
        this.tableNumber = tableNumber;
    }

    public String getOrderId() {
        return orderId;
    }

    public String getClientAgentName() {
        return clientAgentName;
    }

    public String getWaiterAgentName() {
        return waiterAgentName;
    }

    public int getTableNumber() {
        return tableNumber;
    }

    public List<Dish> getItems() {
        return Collections.unmodifiableList(items);
    }

    public void addItem(Dish dish) {
        items.add(dish);
    }

    public RestaurantConstants.OrderState getState() {
        return state;
    }

    public void setState(RestaurantConstants.OrderState state) {
        this.state = state;
    }

    public long getCreatedAtModelMinutes() {
        return createdAtModelMinutes;
    }

    public void setCreatedAtModelMinutes(long createdAtModelMinutes) {
        this.createdAtModelMinutes = createdAtModelMinutes;
    }

    public long getReadyAtModelMinutes() {
        return readyAtModelMinutes;
    }

    public void setReadyAtModelMinutes(long readyAtModelMinutes) {
        this.readyAtModelMinutes = readyAtModelMinutes;
    }

    public long getDeliveredAtModelMinutes() {
        return deliveredAtModelMinutes;
    }

    public void setDeliveredAtModelMinutes(long deliveredAtModelMinutes) {
        this.deliveredAtModelMinutes = deliveredAtModelMinutes;
    }

    @Override
    public String toString() {
        return "Order{" + orderId.substring(0, 8) +
                ", client=" + clientAgentName +
                ", table=" + tableNumber +
                ", items=" + items.size() +
                ", state=" + state + '}';
    }
}