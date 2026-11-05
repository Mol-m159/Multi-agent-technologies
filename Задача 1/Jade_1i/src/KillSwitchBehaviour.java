import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

public class KillSwitchBehaviour extends CyclicBehaviour {

    public static final String KILL_LANGUAGE = "kill";

    private final CalculatorAgent agent;

    public KillSwitchBehaviour(CalculatorAgent a) {
        super(a);
        this.agent = a;
    }

    @Override
    public void action() {
        MessageTemplate mt = MessageTemplate.and(
                MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                MessageTemplate.MatchLanguage(KILL_LANGUAGE));
        ACLMessage msg = myAgent.receive(mt);
        if (msg == null) { block(); return; }

        if (!agent.isCoordinator()) {
            ACLMessage reply = msg.createReply();
            reply.setPerformative(ACLMessage.FAILURE);
            reply.setContent("not-coordinator");
            myAgent.send(reply);
            System.out.println(myAgent.getLocalName() +
                    ": KILL получен, но я не координатор — игнорирую");
            return;
        }

        System.out.println(myAgent.getLocalName() +
                ": KILL-SWITCH — ухожу с должности");

        agent.deregisterCoordinatorService();

        agent.setCoordinator(false);

        agent.setExcludeFromNextElection(true);

        agent.startElectionIfIdle();

        ACLMessage reply = msg.createReply();
        reply.setPerformative(ACLMessage.INFORM);
        reply.setContent("coordinator-resigned");
        myAgent.send(reply);
    }
}