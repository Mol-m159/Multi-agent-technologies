package agents;

import behaviours.WaiterFSMBehaviour;
import behaviours.WaiterMessageReceiverBehaviour;
import common.*;
import jade.core.AID;
import jade.core.Agent;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.domain.FIPAException;
import jade.lang.acl.ACLMessage;
import jade.util.Logger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Агент официанта.
 * Взаимодействует с:
 *   - ClientAgent                 — принимает список блюд, доставляет заказ, принимает уход;
 *   - RestaurantCoordinatorAgent  — передаёт Order, получает ORDER_READY;
 *   - HostessAgent                — сообщает об освобождении столика после уборки.
 * Активные действия (доставка, уборка) выполняются строго последовательно.
 * Входящие сообщения не теряются — они складываются в очередь.
 */
public class WaiterAgent extends Agent {

    private static final long serialVersionUID = 1L;

    private final Logger logger = Logger.getMyLogger(getClass().getName());

    private AID hostessAid;
    private AID coordinatorAid;

    /** Заказы, которые официант ведёт: orderId -> Order. */
    private final Map<String, Order> activeOrders = new ConcurrentHashMap<>();

    /** Поиск заказа по номеру столика: tableNumber -> Order. */
    private final Map<Integer, Order> tableToOrder = new ConcurrentHashMap<>();

    /** Кому отвечать по каждому заказу: orderId -> AID клиента. */
    private final Map<String, AID> orderClients = new ConcurrentHashMap<>();

    /** Очередь входящих сообщений. */
    private final TaskQueue<ACLMessage> incomingQueue = new TaskQueue<>();

    /** Текущее активное действие (null — свободен). */
    private volatile String currentAction = null;

    @Override
    protected void setup() {
        logger.info(getLocalName() + ": официант запущен");

        registerInDF();
        common.AgentRegistry.registerWaiter(getLocalName(), this);

        this.hostessAid = discoverFirst("hostess");
        this.coordinatorAid = discoverFirst("restaurant-coordinator");

        if (hostessAid == null) {
            logger.warning(getLocalName() +
                    ": хостесс не найдена — столики не будут освобождаться");
        }
        if (coordinatorAid == null) {
            logger.warning(getLocalName() +
                    ": координатор не найден — заказы не будут передаваться на кухню");
        }

        addBehaviour(new WaiterMessageReceiverBehaviour(this));
        addBehaviour(new WaiterFSMBehaviour(this));
    }

    @Override
    protected void takeDown() {
        common.AgentRegistry.unregisterWaiter(getLocalName());
        try {
            DFService.deregister(this);
        } catch (FIPAException e) {
            logger.warning(getLocalName()
                    + ": ошибка дерегистрации из DF: " + e.getMessage());
        }

        logger.info(getLocalName() + ": официант завершил работу");
    }

    private void registerInDF() {
        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());

        ServiceDescription sd = new ServiceDescription();
        sd.setType("waiter");
        sd.setName("waiter-service-" + getLocalName());
        dfd.addServices(sd);

        try {
            DFService.register(this, dfd);
            logger.info(getLocalName() + ": зарегистрирован в DF как 'waiter'");
        } catch (FIPAException e) {
            logger.warning(getLocalName() + ": ошибка регистрации в DF: " + e.getMessage());
        }
    }

    private AID discoverFirst(String serviceType) {
        DFAgentDescription template = new DFAgentDescription();
        ServiceDescription sd = new ServiceDescription();
        sd.setType(serviceType);
        template.addServices(sd);
        try {
            DFAgentDescription[] result = DFService.search(this, template);
            if (result != null && result.length > 0) {
                return result[0].getName();
            }
        } catch (FIPAException e) {
            logger.warning(getLocalName() + ": ошибка поиска в DF: " + e.getMessage());
        }
        return null;
    }

    public AID getHostessAid() { return hostessAid; }
    public AID getCoordinatorAid() { return coordinatorAid; }
    public Logger getLogger() { return logger; }
    public TaskQueue<ACLMessage> getIncomingQueue() { return incomingQueue; }

    public Map<String, Order> getActiveOrders() {
        return java.util.Collections.unmodifiableMap(activeOrders);
    }
    public Map<Integer, Order> getTableToOrder() {
        return java.util.Collections.unmodifiableMap(tableToOrder);
    }
    public Map<String, AID> getOrderClients() {
        return java.util.Collections.unmodifiableMap(orderClients);
    }

    public String getCurrentAction() { return currentAction; }

    public void setCurrentAction(String action) {
        boolean wasBusy = this.currentAction != null;
        this.currentAction = action;
        boolean nowBusy = action != null;

        if (!wasBusy && nowBusy) {
            common.StatisticsCollector.get().onStaffBusyStart(getLocalName());
        } else if (wasBusy && !nowBusy) {
            common.StatisticsCollector.get().onStaffBusyEnd(getLocalName());
        }

        if (action == null) {
            logger.info(getLocalName() + ": официант свободен");
        } else {
            logger.info(getLocalName() + ": начало действия '" + action + "'");
        }
    }

    /**
     * Создаёт Order по списку блюд от клиента и сохраняет его.
     *
     * @param clientAid   AID клиента-отправителя
     * @param tableNumber номер столика
     * @param dishes      список блюд
     * @return созданный Order
     */
    public Order createOrder(AID clientAid, int tableNumber, List<Dish> dishes) {
        Order order = new Order(
                clientAid.getLocalName(),
                getLocalName(),
                tableNumber);

        for (Dish d : dishes) {
            order.addItem(d);
        }
        order.setState(RestaurantConstants.OrderState.ACCEPTED);
        order.setCreatedAtModelMinutes(SimulationClock.nowModelMinutes());

        activeOrders.put(order.getOrderId(), order);
        tableToOrder.put(tableNumber, order);
        orderClients.put(order.getOrderId(), clientAid);

        logger.info(getLocalName() + ": сформирован " + order +
                " (позиций=" + order.getItems().size() + ")");
        common.StatisticsCollector.get().onOrderCreated(order);
        return order;
    }

    /**
     * Удаляет заказ из всех коллекций официанта.
     */
    public void removeOrder(Order order) {
        if (order == null) return;
        activeOrders.remove(order.getOrderId());
        orderClients.remove(order.getOrderId());
        tableToOrder.remove(order.getTableNumber());
    }

    /** Удаляет заказ по номеру столика (если он ещё есть в activeOrders). */
    public void removeOrderByTable(int tableNumber) {
        activeOrders.entrySet().removeIf(
                e -> e.getValue().getTableNumber() == tableNumber);
    }
}