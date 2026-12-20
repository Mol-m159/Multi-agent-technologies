package agents;

import behaviours.CoordinatorFSMBehaviour;
import behaviours.CoordinatorMessageReceiverBehaviour;
import common.CookingTask;
import common.Order;
import common.RestaurantConstants;
import common.TaskQueue;
import jade.core.AID;
import jade.core.Agent;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.domain.FIPAException;
import jade.lang.acl.ACLMessage;
import jade.util.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Агент-координатор ресторана.
 * Получает заказы от официантов, разбивает их на задачи приготовления,
 * распределяет задачи между исполнителями через DF и ContractNet, отслеживает выполнение и уведомляет официанта
 * о готовности заказа.
 */
public class RestaurantCoordinatorAgent extends Agent {

    private static final long serialVersionUID = 1L;

    private final Logger logger = Logger.getMyLogger(getClass().getName());

    /** Контекст активного заказа. */
    public static class OrderContext {
        public final Order order;
        public final List<CookingTask> tasks = new ArrayList<>();
        public int completedTasks = 0;
        public AID waiterAid;

        public OrderContext(Order order, AID waiterAid) {
            this.order = order;
            this.waiterAid = waiterAid;
        }
    }

    /** Активные заказы: orderId -> контекст. */
    private final Map<String, OrderContext> orders = new ConcurrentHashMap<>();

    /** Активные задачи: taskId -> задача. */
    private final Map<String, CookingTask> tasks = new ConcurrentHashMap<>();

    /** taskId -> orderId. */
    private final Map<String, String> taskToOrder = new ConcurrentHashMap<>();

    private final TaskQueue<ACLMessage> orderQueue     = new TaskQueue<>();
    private final TaskQueue<ACLMessage> proposalQueue  = new TaskQueue<>();
    private final TaskQueue<ACLMessage> taskDoneQueue  = new TaskQueue<>();

    public TaskQueue<ACLMessage> getOrderQueue()    { return orderQueue; }
    public TaskQueue<ACLMessage> getProposalQueue() { return proposalQueue; }
    public TaskQueue<ACLMessage> getTaskDoneQueue() { return taskDoneQueue; }

    public Map<String, OrderContext> getOrders() {
        return java.util.Collections.unmodifiableMap(orders);
    }
    public Map<String, CookingTask> getTasks() {
        return java.util.Collections.unmodifiableMap(tasks);
    }
    public Map<String, String> getTaskToOrder() {
        return java.util.Collections.unmodifiableMap(taskToOrder);
    }


    @Override
    protected void setup() {
        logger.info(getLocalName() + ": координатор запущен");
        registerInDF();
        common.AgentRegistry.registerCoordinator(getLocalName(), this);
        addBehaviour(new CoordinatorMessageReceiverBehaviour(this));
        addBehaviour(new CoordinatorFSMBehaviour(this));
    }

    @Override
    protected void takeDown() {
        common.AgentRegistry.unregisterCoordinator(getLocalName());
        try {
            DFService.deregister(this);
        } catch (FIPAException e) {
            logger.warning(getLocalName()
                    + ": ошибка дерегистрации из DF: " + e.getMessage());
        }

        logger.info(getLocalName() + ": координатор завершил работу");
    }

    private void registerInDF() {
        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());

        ServiceDescription sd = new ServiceDescription();
        sd.setType("restaurant-coordinator");
        sd.setName("coordinator-service");
        dfd.addServices(sd);

        try {
            DFService.register(this, dfd);
            logger.info(getLocalName() + ": зарегистрирован в DF как 'restaurant-coordinator'");
        } catch (FIPAException e) {
            logger.warning(getLocalName() + ": ошибка регистрации в DF: " + e.getMessage());
        }
    }

    public Logger getLogger() { return logger; }

    /**
     * Регистрирует новый заказ, разбивает его на задачи и возвращает список.
     * Задачи сразу добавляются в коллекции координатора.
     */
    public List<CookingTask> registerOrder(Order order, AID waiterAid) {
        OrderContext ctx = new OrderContext(order, waiterAid);
        orders.put(order.getOrderId(), ctx);

        List<CookingTask> created = new ArrayList<>();
        for (common.Dish dish : order.getItems()) {
            CookingTask task = new CookingTask(
                    order.getOrderId(), dish, order.getTableNumber());
            ctx.tasks.add(task);
            tasks.put(task.getTaskId(), task);
            taskToOrder.put(task.getTaskId(), order.getOrderId());
            taskQueue.offer(task);          // <-- добавить
            created.add(task);
        }

        logger.info(getLocalName() + ": заказ " + order.getOrderId() +
                " разбит на " + created.size() + " задач");
        return created;
    }

    /**
     * Отмечает задачу выполненной. Если все задачи заказа выполнены, возвращает orderId, иначе null.
     */
    public String markTaskCompleted(String taskId) {
        CookingTask task = tasks.remove(taskId);
        if (task == null) {
            logger.warning(getLocalName() + ": TASK_DONE для неизвестной задачи " + taskId);
            return null;
        }
        task.setState(RestaurantConstants.TaskState.COMPLETED);
        String orderId = taskToOrder.remove(taskId);

        OrderContext ctx = orders.get(orderId);
        if (ctx == null) {
            logger.warning(getLocalName() + ": контекст заказа " + orderId + " не найден");
            return null;
        }
        ctx.completedTasks++;
        logger.info(getLocalName() + ": задача " + taskId.substring(0, 8) +
                " выполнена, заказ " + orderId.substring(0, 8) +
                ": " + ctx.completedTasks + "/" + ctx.tasks.size());

        if (ctx.completedTasks >= ctx.tasks.size()) {
            return orderId;
        }
        return null;
    }

    /**
     * Убирает завершённый заказ из коллекций.
     */
    public void removeOrder(String orderId) {
        OrderContext ctx = orders.remove(orderId);
        if (ctx != null) {
            for (CookingTask t : ctx.tasks) {
                tasks.remove(t.getTaskId());
                taskToOrder.remove(t.getTaskId());
            }
        }
    }

    /** Очередь задач, ожидающих распределения. */
    private final TaskQueue<CookingTask> taskQueue = new TaskQueue<>();

    public TaskQueue<CookingTask> getTaskQueue() {
        return taskQueue;
    }
}
