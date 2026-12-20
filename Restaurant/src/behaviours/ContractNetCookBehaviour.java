package behaviours;

import agents.CookAgent;
import common.CookingTask;
import jade.core.behaviours.WakerBehaviour;
import jade.lang.acl.ACLMessage;

/**
 * Приготовление задачи, полученной по ContractNet.
 * Не блокирует поток агента: WakerBehaviour срабатывает через
 * переданное время, после чего отправляется TASK_DONE.
 *
 * Время готовки вычисляется снаружи (в ContractNetResponderBehaviour)
 * и передаётся в конструктор.
 */
public class ContractNetCookBehaviour extends WakerBehaviour {

    private static final long serialVersionUID = 1L;

    private final CookAgent cook;
    private final ACLMessage acceptProposal;
    private final CookingTask task;
    private final String taskId;

    /**
     * @param cook           агент-исполнитель
     * @param acceptProposal исходное ACCEPT_PROPOSAL (для ответа)
     * @param task           задача
     * @param taskId         идентификатор задачи
     * @param cookingMinutes время готовки в модельных минутах
     */
    public ContractNetCookBehaviour(CookAgent cook,
                                    ACLMessage acceptProposal,
                                    CookingTask task,
                                    String taskId,
                                    int cookingMinutes) {
        super(cook, common.SimulationClock.modelMinutesToRealMillis(cookingMinutes));
        this.cook = cook;
        this.acceptProposal = acceptProposal;
        this.task = task;
        this.taskId = taskId;
    }

    @Override
    protected void onWake() {
        ACLMessage inform = new ACLMessage(ACLMessage.INFORM);
        inform.addReceiver(acceptProposal.getSender());
        inform.setConversationId("TASK_DONE:" + taskId);
        inform.setContent("READY|" + task.getDish().toMessageString());
        cook.send(inform);

        cook.finishCooking();
        System.out.println("[" + cook.getLocalName() + "] приготовил: "
                + task.getDish().getName());
    }
}