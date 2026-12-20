package agents;

import behaviours.ContractNetResponderBehaviour;
import behaviours.ContractNetCookBehaviour;
import common.Dish;
import jade.core.Agent;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.domain.FIPAException;
import jade.lang.acl.ACLMessage;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Базовый агент-исполнитель (повар/бармен).
 * Работает по ContractNet:
 *   CFP -> PROPOSE (если свободен и специализация совпадает) / REFUSE
 *   ACCEPT_PROPOSAL -> приготовление -> INFORM с TASK_DONE:<taskId>
 * Пока готовит, busy = true; новые CFP получают REFUSE «занят».
 */
public abstract class CookAgent extends Agent {

    private static final long serialVersionUID = 1L;

    /** Состояние исполнителя. */
    private enum State {
        FREE,           // свободен
        RESERVED,       // зарезервирован под задачу (после PROPOSE)
        COOKING         // готовит (после ACCEPT_PROPOSAL)
    }

    /** Атомарное состояние: (state, taskId). taskId == null для FREE. */
    private static final class CookState {
        final State state;
        final String taskId;

        CookState(State state, String taskId) {
            this.state = state;
            this.taskId = taskId;
        }
    }

    private final AtomicReference<CookState> state =
            new AtomicReference<>(new CookState(State.FREE, null));

    /** Специализация агента: DRINK / HOT / COLD. */
    protected abstract Dish.DishType getDishType();

    /** Тип сервиса в DF: bartender / hot-cook / cold-cook. */
    protected abstract String getServiceName();

    @Override
    protected void setup() {
        registerInDF();
        common.AgentRegistry.registerCook(getLocalName(), this);
        addBehaviour(new ContractNetResponderBehaviour(this));
        System.out.println("[" + getLocalName() + "] запущен, специализация: " + getDishType());
    }

    @Override
    protected void takeDown() {
        common.AgentRegistry.unregisterCook(getLocalName());
        try {
            DFService.deregister(this);
        } catch (FIPAException e) {
            System.err.println("[" + getLocalName() + "] ошибка дерегистрации в DF: " + e.getMessage());
        }
        System.out.println("[" + getLocalName() + "] завершён");
    }

    public boolean accepts(Dish dish) {
        return dish != null && dish.getType() == getDishType();
    }

    public boolean isBusy() {
        return state.get().state != State.FREE;
    }

    /** Зарезервирован ли агент под конкретную задачу. */
    public boolean isReservedFor(String taskId) {
        CookState s = state.get();
        return s.state == State.RESERVED
                && taskId != null
                && taskId.equals(s.taskId);
    }

    /**
     * Атомарно пытается зарезервировать агента под задачу.
     * @return true, если агент был FREE и успешно зарезервирован;
     *         false, если уже занят/зарезервирован.
     */
    public boolean tryReserve(String taskId) {
        if (taskId == null) return false;
        CookState current = state.get();
        if (current.state != State.FREE) {
            return false;
        }
        CookState reserved = new CookState(State.RESERVED, taskId);
        if (state.compareAndSet(current, reserved)) {
            common.StatisticsCollector.get().onStaffBusyStart(getLocalName());
            return true;
        }
        return false;
    }

    /** Готовит ли агент именно эту задачу (состояние COOKING). */
    public boolean isCookingFor(String taskId) {
        CookState s = state.get();
        return s.state == State.COOKING
                && taskId != null
                && taskId.equals(s.taskId);
    }

    /** Освободить резерв (REJECT_PROPOSAL, тайм-аут). */
    public void releaseReservation() {
        CookState current = state.get();
        if (current.state == State.RESERVED) {
            CookState free = new CookState(State.FREE, null);
            if (state.compareAndSet(current, free)) {
                common.StatisticsCollector.get().onStaffBusyEnd(getLocalName());
            }
        }
    }

    /** Начать фактическое приготовление (ACCEPT_PROPOSAL). */
    public void startCooking() {
        CookState current = state.get();
        if (current.state == State.RESERVED) {
            CookState cooking = new CookState(State.COOKING, current.taskId);
            state.compareAndSet(current, cooking);
            // активность уже учтена в tryReserve, повторно не начинаем
        }
    }

    /** Завершить приготовление (TASK_DONE). */
    public void finishCooking() {
        CookState current = state.get();
        if (current.state == State.COOKING) {
            CookState free = new CookState(State.FREE, null);
            if (state.compareAndSet(current, free)) {
                common.StatisticsCollector.get().onStaffBusyEnd(getLocalName());
            }
        }
    }

    public void sendRefuse(ACLMessage request, String reason) {
        ACLMessage refuse = request.createReply();
        refuse.setPerformative(ACLMessage.REFUSE);
        refuse.setConversationId(request.getConversationId());
        refuse.setContent(reason);
        send(refuse);
    }

    public void sendTaskFailure(ACLMessage request, String taskId, String reason) {
        ACLMessage failure = request.createReply();
        failure.setPerformative(ACLMessage.FAILURE);
        failure.setConversationId("TASK_DONE:" + taskId);
        failure.setContent(reason);
        send(failure);
    }

    private void registerInDF() {
        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());

        ServiceDescription sd = new ServiceDescription();
        sd.setType(getServiceName());
        sd.setName(getLocalName() + "-" + getServiceName());
        dfd.addServices(sd);

        try {
            DFService.register(this, dfd);
        } catch (FIPAException e) {
            System.err.println("[" + getLocalName() + "] ошибка регистрации в DF: " + e.getMessage());
        }
    }
}