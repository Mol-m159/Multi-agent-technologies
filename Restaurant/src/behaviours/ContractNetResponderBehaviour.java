package behaviours;

import agents.CookAgent;
import common.CookingTask;
import common.Dish;
import common.StatisticsCollector;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.WakerBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * ContractNet-ответчик для повара/бармена.
 *
 * Обрабатывает:
 *   - CFP             -> PROPOSE (резерв) / REFUSE
 *   - ACCEPT_PROPOSAL -> резерв -> приготовление (ContractNetCookBehaviour)
 *   - REJECT_PROPOSAL -> освобождение резерва
 *
 * Резерв освобождается также по тайм-ауту, если координатор не ответил
 * ни ACCEPT_PROPOSAL, ни REJECT_PROPOSAL.
 */
public class ContractNetResponderBehaviour extends CyclicBehaviour {

    private static final long serialVersionUID = 1L;

    /** Тайм-аут ожидания ответа координатора на PROPOSE (реальные мс). */
    private static final long RESERVATION_TIMEOUT_MS = 5000L;

    private final CookAgent cook;

    /** Задачи, по которым отправлен PROPOSE и ждём ACCEPT_PROPOSAL/REJECT_PROPOSAL. */
    private final Map<String, CookingTask> proposedTasks = new HashMap<>();

    public ContractNetResponderBehaviour(CookAgent cook) {
        super(cook);
        this.cook = cook;
    }

    @Override
    public void action() {
        MessageTemplate mt = MessageTemplate.or(
                MessageTemplate.MatchPerformative(ACLMessage.CFP),
                MessageTemplate.or(
                        MessageTemplate.MatchPerformative(ACLMessage.ACCEPT_PROPOSAL),
                        MessageTemplate.MatchPerformative(ACLMessage.REJECT_PROPOSAL)));
        ACLMessage msg = cook.receive(mt);

        if (msg == null) {
            block();
            return;
        }

        int perf = msg.getPerformative();
        if (perf == ACLMessage.CFP) {
            handleCfp(msg);
        } else if (perf == ACLMessage.ACCEPT_PROPOSAL) {
            handleAcceptProposal(msg);
        } else if (perf == ACLMessage.REJECT_PROPOSAL) {
            handleRejectProposal(msg);
        }
    }

    // CFP
    private void handleCfp(ACLMessage cfp) {
        String taskId = cfp.getConversationId();
        if (taskId == null) {
            cook.sendRefuse(cfp, "нет conversationId");
            StatisticsCollector.get().onCookRefusal();
            return;
        }

        CookingTask task;
        try {
            task = (CookingTask) cfp.getContentObject();
        } catch (Exception e) {
            cook.sendRefuse(cfp, "не удалось разобрать задачу");
            StatisticsCollector.get().onCookRefusal();
            return;
        }

        Dish dish = task.getDish();

        if (!cook.accepts(dish)) {
            cook.sendRefuse(cfp, "не моя специализация: " + dish.getType());
            StatisticsCollector.get().onCookRefusal();
            return;
        }

        if (!cook.tryReserve(taskId)) {
            cook.sendRefuse(cfp, "занят приготовлением");
            StatisticsCollector.get().onCookRefusal();
            return;
        }

        proposedTasks.put(taskId, task);

        ACLMessage propose = cfp.createReply();
        propose.setPerformative(ACLMessage.PROPOSE);
        propose.setConversationId(taskId);
        propose.setContent("готов приготовить: " + dish.getName());
        cook.send(propose);

        cook.addBehaviour(new ReservationTimeoutBehaviour(cook, taskId));

        System.out.println("[" + cook.getLocalName() + "] PROPOSE для задачи "
                + taskId.substring(0, 8) + " (" + dish.getName() + ")");
    }

    // ACCEPT_PROPOSAL
    private void handleAcceptProposal(ACLMessage accept) {
        String taskId = accept.getConversationId();
        if (taskId == null) {
            return;
        }

        CookingTask task = proposedTasks.remove(taskId);

        if (task == null) {
            // Задачи нет в proposedTasks. Возможные причины:
            //  - резерв снят по тайм-ауту (ReservationTimeoutBehaviour);
            //  - пришёл REJECT_PROPOSAL и мы уже освободили резерв;
            //  - повторный ACCEPT_PROPOSAL для уже готовящейся задачи.
            if (cook.isCookingFor(taskId)) {
                // Уже готовим эту задачу — повторный ACCEPT_PROPOSAL, игнорируем.
                System.out.println("[" + cook.getLocalName() + "] повторный ACCEPT_PROPOSAL для "
                        + "уже готовящейся задачи " + taskId.substring(0, 8) + ", игнорируем");
                return;
            }
            // Не готовим эту задачу — сообщаем координатору, чтобы он вернул её в очередь.
            System.out.println("[" + cook.getLocalName() + "] ACCEPT_PROPOSAL для "
                    + "неизвестной задачи " + taskId.substring(0, 8));
            cook.sendTaskFailure(accept, taskId, "задача не найдена в proposedTasks");
            return;
        }

        if (!cook.isReservedFor(taskId)) {
            // Резерв уже снят (тайм-аут или REJECT), но ACCEPT пришёл поздно.
            cook.sendTaskFailure(accept, taskId, "резерв снят");
            return;
        }

        cook.startCooking();

        int cookingMinutes = task.getDish().getRandomCookingTime(
                java.util.concurrent.ThreadLocalRandom.current());

        cook.addBehaviour(new ContractNetCookBehaviour(
                cook, accept, task, taskId, cookingMinutes));
    }

    // REJECT_PROPOSAL
    private void handleRejectProposal(ACLMessage reject) {
        String taskId = reject.getConversationId();
        if (taskId == null) {
            return;
        }

        proposedTasks.remove(taskId);

        if (cook.isReservedFor(taskId)) {
            cook.releaseReservation();
            System.out.println("[" + cook.getLocalName() + "] REJECT_PROPOSAL для задачи "
                    + taskId.substring(0, 8) + ", резерв снят");
        }
    }

    // Тайм-аут резерва
    private class ReservationTimeoutBehaviour extends WakerBehaviour {
        private static final long serialVersionUID = 1L;
        private final String taskId;

        ReservationTimeoutBehaviour(CookAgent cook, String taskId) {
            super(cook, RESERVATION_TIMEOUT_MS);
            this.taskId = taskId;
        }

        @Override
        protected void onWake() {
            if (cook.isReservedFor(taskId)) {
                proposedTasks.remove(taskId);
                cook.releaseReservation();
                System.out.println("[" + cook.getLocalName() +
                        "] тайм-аут ожидания ответа на PROPOSE для задачи " +
                        taskId.substring(0, 8) + ", резерв снят");
            }
        }
    }
}