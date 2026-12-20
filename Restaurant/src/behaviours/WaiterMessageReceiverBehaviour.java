package behaviours;

import agents.WaiterAgent;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

/**
 * Принимает входящие сообщения и складывает их в очередь агента.
 */
public class WaiterMessageReceiverBehaviour extends CyclicBehaviour {

    private static final long serialVersionUID = 1L;

    private final WaiterAgent waiter;

    public WaiterMessageReceiverBehaviour(WaiterAgent waiter) {
        super(waiter);
        this.waiter = waiter;
    }

    @Override
    public void action() {
        MessageTemplate mt = MessageTemplate.or(
                MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                MessageTemplate.MatchPerformative(ACLMessage.INFORM));

        ACLMessage msg = waiter.receive(mt);
        if (msg != null) {
            waiter.getIncomingQueue().offer(msg);
            common.StatisticsCollector.get().sampleQueues(0, 0, 0, 0,
                    waiter.getIncomingQueue().size());
            waiter.getLogger().info(waiter.getLocalName() +
                    ": сообщение в очередь: " + msg.getPerformative() +
                    " conv=" + msg.getConversationId() +
                    " от " + msg.getSender().getLocalName());
        } else {
            block();
        }
    }
}