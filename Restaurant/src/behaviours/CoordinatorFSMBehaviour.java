package behaviours;

import agents.RestaurantCoordinatorAgent;
import common.CookingTask;
import common.Order;
import jade.core.AID;
import jade.core.behaviours.Behaviour;
import jade.core.behaviours.FSMBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Координатор ресторана — асинхронная обработка задач.
 * Одно состояние IDLE, в каждом action():
 *   0) NEW_ORDER — регистрируем заказ, создаём задачи;
 *   1) TASK_DONE / FAILURE — отмечаем выполнение / возвращаем в очередь;
 *   2) PROPOSE / REFUSE — выбираем исполнителя / обрабатываем отказ;
 *   3) тайм-ауты ожидания PROPOSE — снимаем зависшие CFP;
 *   4) CFP по задачам — рассылаем с учётом retryAfter.
 */
public class CoordinatorFSMBehaviour extends FSMBehaviour {

    private static final long serialVersionUID = 1L;

    private static final String S_IDLE = "IDLE";

    /** Тайм-аут ожидания PROPOSE после CFP (реальные мс). */
    private static final long PROPOSAL_TIMEOUT_MS = 3000L;

    /** Задержка перед повторной попыткой CFP, если исполнителей нет (реальные мс). */
    private static final long RETRY_DELAY_MS = 3000L;

    private final RestaurantCoordinatorAgent coordinator;

    /** Задачи, по которым отправлен CFP: taskId -> множество кандидатов. */
    private final Map<String, Set<AID>> cfpCandidates = new HashMap<>();

    /** Момент истечения ожидания PROPOSE: taskId -> реальное время (мс). */
    private final Map<String, Long> cfpDeadline = new HashMap<>();

    /** Задачи, по которым уже выбран исполнитель (ждём TASK_DONE). */
    private final Set<String> assignedTasks = new HashSet<>();

    /** Кто именно назначен на задачу: taskId -> AID исполнителя. */
    private final Map<String, AID> assignedCookByTask = new HashMap<>();

    /** Задачи, которые рано пытаться рассылать снова: taskId -> время (мс). */
    private final Map<String, Long> retryAfter = new HashMap<>();

    public CoordinatorFSMBehaviour(RestaurantCoordinatorAgent coordinator) {
        super(coordinator);
        this.coordinator = coordinator;

        registerFirstState(new IdleBehaviour(), S_IDLE);
    }

    private class IdleBehaviour extends Behaviour {
        private static final long serialVersionUID = 1L;

        @Override
        public void action() {
            boolean didWork = false;

            didWork |= processNewOrders();
            didWork |= processTaskDone();
            didWork |= processProposals();
            didWork |= processTimeouts();
            didWork |= dispatchCfps();

            common.StatisticsCollector.get().sampleQueues(
                    coordinator.getTaskQueue().size(),
                    coordinator.getOrderQueue().size(),
                    coordinator.getProposalQueue().size(),
                    coordinator.getTaskDoneQueue().size(),
                    0);

            if (!didWork) {
                block(50);
            }
        }

        // 0. NEW_ORDER
        private boolean processNewOrders() {
            boolean any = false;
            ACLMessage msg;
            while ((msg = coordinator.getOrderQueue().poll()) != null) {
                any = true;
                String conv = msg.getConversationId();
                if (conv != null && conv.startsWith("NEW_ORDER:")) {
                    try {
                        Order order = (Order) msg.getContentObject();
                        AID waiterAid = msg.getSender();
                        List<CookingTask> tasks = coordinator.registerOrder(order, waiterAid);
                        coordinator.getLogger().info(coordinator.getLocalName() +
                                ": заказ " + order.getOrderId() +
                                " принят, задач=" + tasks.size());
                    } catch (Exception e) {
                        coordinator.getLogger().warning(coordinator.getLocalName() +
                                ": ошибка NEW_ORDER: " + e.getMessage());
                    }
                }
            }
            return any;
        }

        // 1. TASK_DONE / FAILURE
        private boolean processTaskDone() {
            boolean any = false;
            ACLMessage msg;
            while ((msg = coordinator.getTaskDoneQueue().poll()) != null) {
                any = true;
                String conv = msg.getConversationId();
                int perf = msg.getPerformative();

                if (perf == ACLMessage.INFORM && conv != null
                        && conv.startsWith("TASK_DONE:")) {
                    String taskId = conv.substring("TASK_DONE:".length()).trim();
                    clearTaskState(taskId);

                    String orderId = coordinator.markTaskCompleted(taskId);
                    if (orderId != null) {
                        RestaurantCoordinatorAgent.OrderContext ctx =
                                coordinator.getOrders().get(orderId);
                        if (ctx != null && ctx.waiterAid != null) {
                            common.StatisticsCollector.get().onOrderReady(ctx.order);
                            ACLMessage inform = new ACLMessage(ACLMessage.INFORM);
                            inform.addReceiver(ctx.waiterAid);
                            inform.setConversationId("ORDER_READY:" + orderId);
                            inform.setContent("ready");
                            coordinator.send(inform);
                            coordinator.getLogger().info(coordinator.getLocalName() +
                                    ": заказ " + orderId + " готов");
                        }
                        coordinator.removeOrder(orderId);
                    }
                } else if (perf == ACLMessage.FAILURE || perf == ACLMessage.REFUSE) {
                    common.StatisticsCollector.get().onCookRefusal();
                    if (conv != null && conv.startsWith("TASK_DONE:")) {
                        String taskId = conv.substring("TASK_DONE:".length()).trim();
                        clearTaskState(taskId);
                        CookingTask task = coordinator.getTasks().get(taskId);
                        if (task != null) {
                            retryAfter.put(taskId, System.currentTimeMillis() + RETRY_DELAY_MS);
                            coordinator.getTaskQueue().offer(task);
                        }
                    }
                    coordinator.getLogger().warning(coordinator.getLocalName() +
                            ": исполнитель " + msg.getSender().getLocalName() +
                            " не выполнил задачу: " + msg.getContent());
                }
            }
            return any;
        }

        // 2. PROPOSE / REFUSE
        private boolean processProposals() {
            boolean any = false;
            ACLMessage msg;
            while ((msg = coordinator.getProposalQueue().poll()) != null) {
                any = true;
                String taskId = msg.getConversationId();
                if (taskId == null) continue;

                boolean isRefuse = msg.getPerformative() == ACLMessage.REFUSE;

                if (!isRefuse
                        && assignedTasks.contains(taskId)) {
                    sendRejectProposal(taskId, msg.getSender());
                    coordinator.getLogger().info(coordinator.getLocalName() +
                            ": задача " + taskId.substring(0, 8) +
                            " уже назначена, " + msg.getSender().getLocalName() +
                            " получил REJECT_PROPOSAL");
                    continue;
                }

                Set<AID> candidates = cfpCandidates.get(taskId);

                if (msg.getPerformative() == ACLMessage.PROPOSE) {
                    if (candidates == null || !candidates.contains(msg.getSender())) {
                        // Кандидат не из нашего CFP — всё равно освобождаем его резерв.
                        sendRejectProposal(taskId, msg.getSender());
                        continue;
                    }
                    assignedTasks.add(taskId);
                    assignedCookByTask.put(taskId, msg.getSender());

                    ACLMessage accept = new ACLMessage(ACLMessage.ACCEPT_PROPOSAL);
                    accept.addReceiver(msg.getSender());
                    accept.setConversationId(taskId);
                    accept.setContent(taskId);
                    coordinator.send(accept);

                    coordinator.getLogger().info(coordinator.getLocalName() +
                            ": задача " + taskId.substring(0, 8) +
                            " назначена " + msg.getSender().getLocalName());

                    // Остальным кандидатам — REJECT_PROPOSAL, чтобы освободить их резерв.
                    for (AID candidate : candidates) {
                        if (!candidate.equals(msg.getSender())) {
                            sendRejectProposal(taskId, candidate);
                        }
                    }
                } else if (isRefuse) {
                    common.StatisticsCollector.get().onCookRefusal();
                    AID assignedCook = assignedCookByTask.get(taskId);

                    if (assignedCook != null && assignedCook.equals(msg.getSender())) {
                        // Назначенный исполнитель отказался — снимаем назначение.
                        clearTaskState(taskId);
                        CookingTask task = coordinator.getTasks().get(taskId);
                        if (task != null) {
                            coordinator.getTaskQueue().offer(task);
                        }
                        retryAfter.put(taskId, System.currentTimeMillis() + RETRY_DELAY_MS);
                        coordinator.getLogger().info(coordinator.getLocalName() +
                                ": исполнитель " + msg.getSender().getLocalName() +
                                " отказался от назначенной задачи " +
                                taskId.substring(0, 8) + ", задача возвращена в очередь");
                    } else if (candidates != null && candidates.contains(msg.getSender())) {
                        // Отказ от кандидата, который не был выбран — убираем из списка.
                        candidates.remove(msg.getSender());
                        if (candidates.isEmpty() && !assignedTasks.contains(taskId)) {
                            clearTaskState(taskId);
                            CookingTask task = coordinator.getTasks().get(taskId);
                            if (task != null) {
                                coordinator.getTaskQueue().offer(task);
                            }
                            retryAfter.put(taskId, System.currentTimeMillis() + RETRY_DELAY_MS);
                            coordinator.getLogger().info(coordinator.getLocalName() +
                                    ": все кандидаты отказались от задачи " +
                                    taskId.substring(0, 8) + ", задача возвращена в очередь");
                        }
                    }
                }
            }
            return any;
        }

        private void sendRejectProposal(String taskId, AID receiver) {
            ACLMessage reject = new ACLMessage(ACLMessage.REJECT_PROPOSAL);
            reject.addReceiver(receiver);
            reject.setConversationId(taskId);
            reject.setContent(taskId);
            coordinator.send(reject);
        }

        // 3. Тайм-ауты ожидания PROPOSE
        private boolean processTimeouts() {
            boolean any = false;
            long now = System.currentTimeMillis();

            Set<String> expired = new HashSet<>();
            for (Map.Entry<String, Long> e : cfpDeadline.entrySet()) {
                if (e.getValue() <= now) {
                    expired.add(e.getKey());
                }
            }

            for (String taskId : expired) {
                any = true;
                cfpDeadline.remove(taskId);

                if (assignedTasks.contains(taskId)) {
                    continue;
                }

                cfpCandidates.remove(taskId);
                CookingTask task = coordinator.getTasks().get(taskId);
                if (task != null) {
                    coordinator.getTaskQueue().offer(task);
                }
                retryAfter.put(taskId, now + RETRY_DELAY_MS);
                common.StatisticsCollector.get().onCookRefusal();
                coordinator.getLogger().warning(coordinator.getLocalName() +
                        ": тайм-аут ожидания PROPOSE для задачи " +
                        taskId.substring(0, 8) + ", задача возвращена в очередь");
            }
            return any;
        }

        // 4. CFP
        private boolean dispatchCfps() {
            long now = System.currentTimeMillis();
            CookingTask task = null;
            int size = coordinator.getTaskQueue().size();
            for (int i = 0; i < size; i++) {
                CookingTask t = coordinator.getTaskQueue().poll();
                if (t == null) break;

                String taskId = t.getTaskId();

                if (assignedTasks.contains(taskId)
                        || cfpCandidates.containsKey(taskId)) {
                    coordinator.getTaskQueue().offer(t);
                    continue;
                }

                Long retry = retryAfter.get(taskId);
                if (retry != null && retry > now) {
                    coordinator.getTaskQueue().offer(t);
                    continue;
                }

                task = t;
                break;
            }
            if (task == null) {
                return false;
            }

            String taskId = task.getTaskId();
            retryAfter.remove(taskId);

            String serviceType = task.getRequiredServiceType();
            if (serviceType == null) {
                coordinator.getLogger().warning(coordinator.getLocalName() +
                        ": неизвестный тип блюда для задачи " + taskId +
                        ", задача отложена");
                coordinator.getTaskQueue().offer(task);
                retryAfter.put(taskId, now + RETRY_DELAY_MS);
                return true;
            }

            DFAgentDescription template = new DFAgentDescription();
            ServiceDescription sd = new ServiceDescription();
            sd.setType(serviceType);
            template.addServices(sd);

            try {
                DFAgentDescription[] result = DFService.search(
                        coordinator, template);
                if (result == null || result.length == 0) {
                    coordinator.getLogger().warning(coordinator.getLocalName() +
                            ": не найдено исполнителей типа " + serviceType +
                            " для задачи " + taskId.substring(0, 8) +
                            ", повтор через " + RETRY_DELAY_MS + " мс");
                    coordinator.getTaskQueue().offer(task);
                    retryAfter.put(taskId, now + RETRY_DELAY_MS);
                    return true;
                }

                Set<AID> candidates = new HashSet<>();
                for (DFAgentDescription dfd : result) {
                    AID cook = dfd.getName();
                    candidates.add(cook);

                    ACLMessage cfp = new ACLMessage(ACLMessage.CFP);
                    cfp.addReceiver(cook);
                    cfp.setConversationId(taskId);
                    cfp.setContentObject(task);
                    coordinator.send(cfp);
                }
                cfpCandidates.put(taskId, candidates);
                cfpDeadline.put(taskId, now + PROPOSAL_TIMEOUT_MS);
                coordinator.getLogger().info(coordinator.getLocalName() +
                        ": CFP отправлен " + candidates.size() +
                        " исполнителям типа " + serviceType +
                        " для задачи " + taskId.substring(0, 8));
            } catch (Exception e) {
                coordinator.getLogger().warning(coordinator.getLocalName() +
                        ": ошибка поиска исполнителей: " + e.getMessage());
                coordinator.getTaskQueue().offer(task);
                retryAfter.put(taskId, now + RETRY_DELAY_MS);
            }
            return true;
        }

        // Очистка состояния задачи
        private void clearTaskState(String taskId) {
            cfpCandidates.remove(taskId);
            cfpDeadline.remove(taskId);
            assignedTasks.remove(taskId);
            assignedCookByTask.remove(taskId);
            retryAfter.remove(taskId);
        }

        @Override
        public boolean done() {
            return false;
        }

        @Override
        public int onEnd() {
            return 0;
        }
    }
}