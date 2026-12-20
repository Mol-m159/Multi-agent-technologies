package behaviours;

import agents.RestaurantCoordinatorAgent;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

/**
 * Принимает входящие сообщения координатора и складывает их в очередь.
 */
public class CoordinatorMessageReceiverBehaviour extends CyclicBehaviour {

    private static final long serialVersionUID = 1L;

    private final RestaurantCoordinatorAgent coordinator;

    public CoordinatorMessageReceiverBehaviour(RestaurantCoordinatorAgent coordinator) {
        super(coordinator);
        this.coordinator = coordinator;
    }

    @Override
    public void action() {
        MessageTemplate mt = MessageTemplate.or(
                MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                MessageTemplate.or(
                        MessageTemplate.MatchPerformative(ACLMessage.INFORM),
                        MessageTemplate.or(
                                MessageTemplate.MatchPerformative(ACLMessage.PROPOSE),
                                MessageTemplate.or(
                                        MessageTemplate.MatchPerformative(ACLMessage.REFUSE),
                                        MessageTemplate.or(
                                                MessageTemplate.MatchPerformative(ACLMessage.FAILURE),
                                                MessageTemplate.or(
                                                        MessageTemplate.MatchPerformative(ACLMessage.ACCEPT_PROPOSAL),
                                                        MessageTemplate.MatchPerformative(ACLMessage.REJECT_PROPOSAL)))))));

        ACLMessage msg = coordinator.receive(mt);
        if (msg == null) {
            block();
            return;
        }

        String conv = msg.getConversationId();
        int perf = msg.getPerformative();

        if (conv != null && conv.startsWith("NEW_ORDER:")) {
            coordinator.getOrderQueue().offer(msg);
        } else if (perf == ACLMessage.PROPOSE || perf == ACLMessage.REFUSE) {
            coordinator.getProposalQueue().offer(msg);
        } else if ((conv != null && conv.startsWith("TASK_DONE:"))
                || perf == ACLMessage.FAILURE) {
            coordinator.getTaskDoneQueue().offer(msg);
        } else {
            coordinator.getLogger().warning(
                    coordinator.getLocalName()
                            + ": неклассифицированное сообщение: "
                            + perf + " conv=" + conv
                            + " от " + msg.getSender().getLocalName());
        }

        coordinator.getLogger().info(coordinator.getLocalName() +
                ": сообщение в очередь: " + perf + " conv=" + conv +
                " от " + msg.getSender().getLocalName());
    }
}