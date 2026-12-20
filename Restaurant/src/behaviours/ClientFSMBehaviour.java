package behaviours;

import agents.ClientAgent;
import common.Dish;
import common.RestaurantConstants;
import common.SimulationClock;
import jade.core.behaviours.Behaviour;
import jade.core.behaviours.FSMBehaviour;
import jade.core.behaviours.OneShotBehaviour;
import jade.core.behaviours.WakerBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Поведение клиента.
 * Состояния:
 *   REQUEST_TABLE  — просим у HostessAgent свободный столик
 *   FORM_ORDER     — формируем список блюд
 *   SEND_ORDER     — отправляем список блюд официанту
 *   WAIT_DELIVERY  — ждём доставку от официанта
 *   MEAL           — клиент ест
 *   FINISH         — сообщаем об уходе
 *   DONE           — терминальное состояние
 */
public class ClientFSMBehaviour extends FSMBehaviour {

    private static final long serialVersionUID = 1L;
    /** Тайм-аут ожидания ответа хостесс (реальные мс). */
    private static final long REQUEST_TABLE_TIMEOUT_MS = 5_000L;

    private static final String S_REQUEST_TABLE = "REQUEST_TABLE";
    private static final String S_FORM_ORDER    = "FORM_ORDER";
    private static final String S_SEND_ORDER    = "SEND_ORDER";
    private static final String S_WAIT_DELIVERY = "WAIT_DELIVERY";
    private static final String S_MEAL          = "MEAL";
    private static final String S_FINISH        = "FINISH";
    private static final String S_DONE          = "DONE";

    private final ClientAgent client;

    private List<Dish> dishes;

    public ClientFSMBehaviour(ClientAgent client) {
        super(client);
        this.client = client;

        registerFirstState(new RequestTableBehaviour(), S_REQUEST_TABLE);
        registerState(new FormOrderBehaviour(), S_FORM_ORDER);
        registerState(new SendOrderBehaviour(), S_SEND_ORDER);
        registerState(new WaitDeliveryBehaviour(), S_WAIT_DELIVERY);
        registerState(new MealBehaviour(), S_MEAL);
        registerState(new FinishBehaviour(), S_FINISH);
        registerLastState(new DoneBehaviour(), S_DONE);

        registerTransition(S_REQUEST_TABLE, S_FORM_ORDER, 1);  // столик дан
        registerTransition(S_REQUEST_TABLE, S_DONE,        0);  // мест нет

        registerTransition(S_FORM_ORDER, S_SEND_ORDER, 1);   // список блюд не пуст
        registerTransition(S_FORM_ORDER, S_FINISH,     0);   // список пуст

        registerDefaultTransition(S_SEND_ORDER, S_WAIT_DELIVERY);
        registerTransition(S_WAIT_DELIVERY, S_MEAL,   0);  // доставлено
        registerTransition(S_WAIT_DELIVERY, S_FINISH, 1);  // отклонено
        registerDefaultTransition(S_MEAL, S_FINISH);
        registerDefaultTransition(S_FINISH, S_DONE);
    }

    // REQUEST_TABLE: просим у хостесс свободный столик
    private class RequestTableBehaviour extends Behaviour {
        private static final long serialVersionUID = 1L;
        private boolean sent = false;
        private boolean replied = false;
        private boolean success = false;
        private long deadline = -1L;

        @Override
        public void action() {
            if (!sent) {
                ACLMessage req = new ACLMessage(ACLMessage.REQUEST);
                req.addReceiver(client.getHostessAid());
                req.setConversationId("RESERVE_TABLE");
                req.setContent(client.getVisitorCount() + ":" + client.getLocalName());
                client.send(req);
                sent = true;
                deadline = System.currentTimeMillis() + REQUEST_TABLE_TIMEOUT_MS;
            }

            MessageTemplate mt = MessageTemplate.and(
                    MessageTemplate.MatchConversationId("RESERVE_TABLE"),
                    MessageTemplate.or(
                            MessageTemplate.MatchPerformative(ACLMessage.CONFIRM),
                            MessageTemplate.MatchPerformative(ACLMessage.REFUSE)));
            ACLMessage reply = client.receive(mt);
            if (reply != null) {
                replied = true;
                if (reply.getPerformative() == ACLMessage.CONFIRM) {
                    try {
                        client.setTableNumber(Integer.parseInt(reply.getContent().trim()));
                        success = true;
                        common.StatisticsCollector.get().onClientSeated(client.getLocalName());
                        client.getLogger().info(client.getLocalName() +
                                ": получен столик №" + client.getTableNumber());
                    } catch (NumberFormatException e) {
                        client.getLogger().warning(client.getLocalName() +
                                ": некорректный номер столика: " + reply.getContent());
                    }
                } else {
                    client.getLogger().info(client.getLocalName() +
                            ": отказ хостесс: " + reply.getContent());
                    common.StatisticsCollector.get().onClientUnserved(client.getLocalName());
                }
            } else {
                if (System.currentTimeMillis() >= deadline) {
                    replied = true;
                    client.getLogger().warning(client.getLocalName() +
                            ": тайм-аут ожидания ответа хостесс");
                    common.StatisticsCollector.get().onClientUnserved(client.getLocalName());
                } else {
                    block(50);
                }
            }
        }

        @Override
        public boolean done() { return replied; }

        @Override
        public int onEnd() { return success ? 1 : 0; }
    }

    // FORM_ORDER: формируем список блюд
    private class FormOrderBehaviour extends OneShotBehaviour {
        private static final long serialVersionUID = 1L;

        @Override
        public void action() {
            dishes = RestaurantConstants.generateRandomDishes(client.getVisitorCount());
            if (dishes.isEmpty()) {
                client.getLogger().warning(client.getLocalName() +
                        ": список блюд пуст, клиент уходит без заказа");
                common.StatisticsCollector.get().onClientUnserved(client.getLocalName());
                return;
            }
            client.getLogger().info(client.getLocalName() +
                    ": сформирован список блюд, позиций=" + dishes.size());
        }

        @Override
        public int onEnd() {
            return (dishes == null || dishes.isEmpty()) ? 0 : 1;
        }
    }

    // SEND_ORDER: отправляем список блюд официанту
    private class SendOrderBehaviour extends OneShotBehaviour {
        private static final long serialVersionUID = 1L;

        @Override
        public void action() {
            try {
                ACLMessage req = new ACLMessage(ACLMessage.REQUEST);
                req.addReceiver(client.getWaiterAid());
                req.setConversationId("CLIENT_ORDER:" + client.getTableNumber());
                req.setContentObject(new ArrayList<>(dishes));
                client.send(req);
                client.getLogger().info(client.getLocalName() +
                        ": список блюд отправлен официанту " +
                        client.getWaiterAid().getLocalName() +
                        " (столик №" + client.getTableNumber() + ")");
            } catch (Exception e) {
                client.getLogger().warning(client.getLocalName() +
                        ": ошибка отправки списка блюд: " + e.getMessage());
            }
        }
    }

    // WAIT_DELIVERY: ждём, пока официант доставит заказ
    private class WaitDeliveryBehaviour extends Behaviour {
        private static final long serialVersionUID = 1L;
        private boolean delivered = false;
        private boolean rejected = false;

        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.or(
                    MessageTemplate.and(
                            MessageTemplate.MatchConversationId(
                                    "ORDER_DELIVERED:" + client.getTableNumber()),
                            MessageTemplate.MatchPerformative(ACLMessage.INFORM)),
                    MessageTemplate.and(
                            MessageTemplate.MatchConversationId(
                                    "ORDER_REJECTED:" + client.getTableNumber()),
                            MessageTemplate.MatchPerformative(ACLMessage.REFUSE)));

            ACLMessage msg = client.receive(mt);
            if (msg != null) {
                if (msg.getPerformative() == ACLMessage.INFORM) {
                    delivered = true;
                    client.getLogger().info(client.getLocalName() +
                            ": заказ доставлен, столик №" + client.getTableNumber());
                } else {
                    rejected = true;
                    client.getLogger().warning(client.getLocalName() +
                            ": заказ отклонён официантом: " + msg.getContent());
                    common.StatisticsCollector.get().onClientUnserved(client.getLocalName());
                }
            } else {
                block();
            }
        }

        @Override
        public boolean done() { return delivered || rejected; }

        @Override
        public int onEnd() { return rejected ? 1 : 0; }
    }

    // MEAL: клиент ест 30–60 модельных минут
    private class MealBehaviour extends Behaviour {
        private static final long serialVersionUID = 1L;

        private long wakeAt;
        private boolean started = false;
        private boolean finished = false;

        @Override
        public void action() {
            if (!started) {
                started = true;
                finished = false;
                int mealMinutes = RestaurantConstants.MIN_MEAL_TIME
                        + ThreadLocalRandom.current().nextInt(
                        RestaurantConstants.MAX_MEAL_TIME
                                - RestaurantConstants.MIN_MEAL_TIME + 1);
                wakeAt = SimulationClock.nowModelMinutes() + mealMinutes;
                client.getLogger().info(client.getLocalName() +
                        ": клиент начал приём пищи, столик №" + client.getTableNumber() +
                        ", длительность " + mealMinutes + " модельных минут");
            }

            if (SimulationClock.nowModelMinutes() < wakeAt) {
                block(50);
                return;
            }

            if (finished) return;
            finished = true;

            client.getLogger().info(client.getLocalName() +
                    ": клиент закончил приём пищи, столик №" + client.getTableNumber());
        }

        @Override
        public boolean done() { return finished; }

        @Override
        public int onEnd() {
            started = false;
            finished = false;
            return 0;
        }
    }

    // FINISH: сообщаем официанту об уходе
    private class FinishBehaviour extends OneShotBehaviour {
        private static final long serialVersionUID = 1L;

        @Override
        public void action() {
            ACLMessage req = new ACLMessage(ACLMessage.REQUEST);
            req.addReceiver(client.getWaiterAid());
            req.setConversationId("CLIENT_LEFT:" + client.getTableNumber());
            req.setContent(String.valueOf(client.getTableNumber()));
            client.send(req);

            client.getLogger().info(client.getLocalName() +
                    ": сообщил официанту об уходе, столик №" + client.getTableNumber());
        }
    }

    // DONE
    private class DoneBehaviour extends OneShotBehaviour {
        private static final long serialVersionUID = 1L;

        @Override
        public void action() {
            client.getLogger().info(client.getLocalName() + ": завершение работы клиента");
            client.doDelete();
        }
    }
}