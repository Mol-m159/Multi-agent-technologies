package behaviours;

import agents.WaiterAgent;
import common.Dish;
import common.Order;
import common.RestaurantConstants;
import common.SimulationClock;
import jade.core.AID;
import jade.core.behaviours.Behaviour;
import jade.core.behaviours.FSMBehaviour;
import jade.lang.acl.ACLMessage;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Последовательное поведение официанта.
 *
 * Состояния:
 *   IDLE        — ожидание: берём следующее сообщение из очереди
 *   DELIVERING  — несём готовый заказ к столику (DELIVERY_TIME)
 *   CLEANING    — убираем столик (MIN_CLEANING_TIME..MAX_CLEANING_TIME)
 */
public class WaiterFSMBehaviour extends FSMBehaviour {

    private static final long serialVersionUID = 1L;

    private static final String S_IDLE       = "IDLE";
    private static final String S_DELIVERING = "DELIVERING";
    private static final String S_CLEANING   = "CLEANING";

    private final WaiterAgent waiter;

    private enum Action { NONE, DELIVER, CLEAN }
    private Action nextAction = Action.NONE;

    /** Данные для DELIVERING. */
    private Order deliveryOrder;

    /** Данные для CLEANING. */
    private int cleaningTable = -1;

    public WaiterFSMBehaviour(WaiterAgent waiter) {
        super(waiter);
        this.waiter = waiter;

        registerFirstState(new IdleBehaviour(), S_IDLE);
        registerState(new DeliveringBehaviour(), S_DELIVERING);
        registerState(new CleaningBehaviour(), S_CLEANING);

        registerTransition(S_IDLE, S_DELIVERING, 1);
        registerTransition(S_IDLE, S_CLEANING, 2);
        registerTransition(S_IDLE, S_IDLE, 0);
        registerDefaultTransition(S_DELIVERING, S_IDLE);
        registerDefaultTransition(S_CLEANING, S_IDLE);
    }

    // IDLE: разбираем очередь
    private class IdleBehaviour extends Behaviour {
        private static final long serialVersionUID = 1L;

        @Override
        public void action() {
            nextAction = Action.NONE;
            deliveryOrder = null;
            cleaningTable = -1;

            ACLMessage msg = waiter.getIncomingQueue().poll();
            if (msg == null) {
                block(50);
                return;
            }

            String conv = msg.getConversationId();
            if (conv == null) {
                waiter.getLogger().warning(waiter.getLocalName() +
                        ": сообщение без conversationId, игнорируется");
                return;
            }

            if (conv.startsWith("CLIENT_ORDER:")) {
                handleClientOrder(msg, conv);
            } else if (conv.startsWith("ORDER_READY:")) {
                handleOrderReady(msg, conv);
            } else if (conv.startsWith("CLIENT_LEFT:")) {
                handleClientLeft(msg, conv);
            } else if (conv.startsWith("TABLE_CLEANED:")) {
                waiter.getLogger().info(waiter.getLocalName() +
                        ": хостесс подтвердила освобождение: " + msg.getContent());
            } else {
                waiter.getLogger().warning(waiter.getLocalName() +
                        ": неизвестный conversationId=" + conv);
            }
        }

        // CLIENT_ORDER:<tableNumber> — клиент прислал список блюд
        private void handleClientOrder(ACLMessage msg, String conv) {
            try {
                int tableNumber = Integer.parseInt(conv.substring("CLIENT_ORDER:".length()).trim());

                @SuppressWarnings("unchecked")
                List<Dish> dishes = (List<Dish>) msg.getContentObject();

                AID clientAid = msg.getSender();

                if (waiter.getCoordinatorAid() == null) {
                    waiter.getLogger().warning(waiter.getLocalName() +
                            ": координатор недоступен, заказ от клиента " +
                            clientAid.getLocalName() + " (столик №" + tableNumber +
                            ") не принят");

                    ACLMessage reject = new ACLMessage(ACLMessage.REFUSE);
                    reject.addReceiver(clientAid);
                    reject.setConversationId("ORDER_REJECTED:" + tableNumber);
                    reject.setContent("координатор недоступен");
                    waiter.send(reject);
                    return;
                }

                Order order = waiter.createOrder(clientAid, tableNumber, dishes);

                ACLMessage toCoordinator = new ACLMessage(ACLMessage.REQUEST);
                toCoordinator.addReceiver(waiter.getCoordinatorAid());
                toCoordinator.setConversationId("NEW_ORDER:" + order.getOrderId());
                toCoordinator.setContentObject(order);
                waiter.send(toCoordinator);

                waiter.getLogger().info(waiter.getLocalName() +
                        ": заказ " + order.getOrderId() +
                        " передан координатору " +
                        waiter.getCoordinatorAid().getLocalName());
            } catch (Exception e) {
                waiter.getLogger().warning(waiter.getLocalName() +
                        ": ошибка обработки CLIENT_ORDER: " + e.getMessage());
            }
            nextAction = Action.NONE;
        }


        // ORDER_READY:<orderId> — координатор сообщил о готовности
        private void handleOrderReady(ACLMessage msg, String conv) {
            String orderId = conv.substring("ORDER_READY:".length()).trim();
            Order order = waiter.getActiveOrders().get(orderId);
            if (order == null) {
                waiter.getLogger().warning(waiter.getLocalName() +
                        ": ORDER_READY для неизвестного заказа " + orderId);
                nextAction = Action.NONE;
                return;
            }
            order.setState(RestaurantConstants.OrderState.READY);
            deliveryOrder = order;
            nextAction = Action.DELIVER;
            waiter.getLogger().info(waiter.getLocalName() +
                    ": получено уведомление о готовности " + orderId);
        }

        // CLIENT_LEFT:<tableNumber> — клиент ушёл
        private void handleClientLeft(ACLMessage msg, String conv) {
            int tableNumber;
            try {
                tableNumber = Integer.parseInt(
                        conv.substring("CLIENT_LEFT:".length()).trim());
            } catch (NumberFormatException e) {
                waiter.getLogger().warning(waiter.getLocalName() +
                        ": CLIENT_LEFT с некорректным номером столика: " + conv);
                nextAction = Action.NONE;
                return;
            }

            Order order = waiter.getTableToOrder().get(tableNumber);
            if (order != null) {
                order.setState(RestaurantConstants.OrderState.COMPLETED);
                common.StatisticsCollector.get().onClientServed(order);
            } else {
                waiter.getLogger().warning(waiter.getLocalName() +
                        ": CLIENT_LEFT для столика №" + tableNumber +
                        ", заказ не найден, но уборку выполним");
            }

            cleaningTable = tableNumber;
            nextAction = Action.CLEAN;
            waiter.getLogger().info(waiter.getLocalName() +
                    ": клиент ушёл, столик №" + tableNumber + " ждёт уборки");
        }

        @Override
        public boolean done() {
            return nextAction != Action.NONE;
        }

        @Override
        public int onEnd() {
            return nextAction == Action.DELIVER ? 1
                    : nextAction == Action.CLEAN ? 2
                    : 0;
        }
    }

    // DELIVERING: несём заказ к столику
    private class DeliveringBehaviour extends Behaviour {
        private static final long serialVersionUID = 1L;

        private long wakeAt;
        private boolean started = false;
        private boolean finished = false;

        @Override
        public void action() {
            if (!started) {
                started = true;
                finished = false;
                waiter.setCurrentAction("DELIVERING order=" +
                        (deliveryOrder != null ? deliveryOrder.getOrderId() : "?"));
                wakeAt = SimulationClock.nowModelMinutes()
                        + RestaurantConstants.DELIVERY_TIME;
                waiter.getLogger().info(waiter.getLocalName() +
                        ": доставка заказа " +
                        (deliveryOrder != null ? deliveryOrder.getOrderId() : "?") +
                        " к столику №" +
                        (deliveryOrder != null ? deliveryOrder.getTableNumber() : -1));
            }

            if (SimulationClock.nowModelMinutes() < wakeAt) {
                block(50);
                return;
            }

            if (finished) return;
            finished = true;

            if (deliveryOrder == null) return;

            AID clientAid = waiter.getOrderClients().get(deliveryOrder.getOrderId());
            if (clientAid == null) {
                waiter.getLogger().warning(waiter.getLocalName() +
                        ": неизвестен клиент для заказа " +
                        deliveryOrder.getOrderId());
                return;
            }

            ACLMessage inform = new ACLMessage(ACLMessage.INFORM);
            inform.addReceiver(clientAid);
            inform.setConversationId("ORDER_DELIVERED:" +
                    deliveryOrder.getTableNumber());
            inform.setContent("delivered");
            waiter.send(inform);

            deliveryOrder.setState(RestaurantConstants.OrderState.DELIVERED);
            deliveryOrder.setDeliveredAtModelMinutes(SimulationClock.nowModelMinutes());
            common.StatisticsCollector.get().onOrderDelivered(deliveryOrder);

            waiter.getLogger().info(waiter.getLocalName() +
                    ": заказ " + deliveryOrder.getOrderId() +
                    " доставлен клиенту " + clientAid.getLocalName() +
                    " (столик №" + deliveryOrder.getTableNumber() + ")");
        }

        @Override
        public boolean done() { return finished; }

        @Override
        public int onEnd() {
            waiter.setCurrentAction(null);
            started = false;   // сброс для следующего входа
            finished = false;
            return 0;
        }
    }


    // CLEANING: убираем столик
    private class CleaningBehaviour extends Behaviour {
        private static final long serialVersionUID = 1L;

        private long wakeAt;
        private boolean started = false;
        private boolean finished = false;

        @Override
        public void action() {
            if (!started) {
                started = true;
                finished = false;
                waiter.setCurrentAction("CLEANING table=" + cleaningTable);
                int cleaningMinutes = RestaurantConstants.MIN_CLEANING_TIME
                        + ThreadLocalRandom.current().nextInt(
                        RestaurantConstants.MAX_CLEANING_TIME
                                - RestaurantConstants.MIN_CLEANING_TIME + 1);
                wakeAt = SimulationClock.nowModelMinutes()
                        + cleaningMinutes;
                waiter.getLogger().info(waiter.getLocalName() +
                        ": уборка столика №" + cleaningTable + " начата");
            }

            if (SimulationClock.nowModelMinutes() < wakeAt) {
                block(50);
                return;
            }

            if (finished) return;
            finished = true;

            if (waiter.getHostessAid() != null) {
                ACLMessage req = new ACLMessage(ACLMessage.REQUEST);
                req.addReceiver(waiter.getHostessAid());
                req.setConversationId("TABLE_CLEANED:" + cleaningTable);
                req.setContent(String.valueOf(cleaningTable));
                waiter.send(req);
                waiter.getLogger().info(waiter.getLocalName() +
                        ": сообщил хостесс об освобождении столика №" + cleaningTable);
            } else {
                waiter.getLogger().warning(waiter.getLocalName() +
                        ": хостесс недоступна, столик №" + cleaningTable +
                        " не освобождён");
            }

            Order order = waiter.getTableToOrder().get(cleaningTable);
            if (order != null) {
                waiter.removeOrder(order);
            } else {
                waiter.removeOrderByTable(cleaningTable);
            }
        }

        @Override
        public boolean done() {
            return finished;
        }

        @Override
        public int onEnd() {
            waiter.setCurrentAction(null);
            started = false;     // сброс для следующего входа
            finished = false;
            return 0;
        }
    }
}