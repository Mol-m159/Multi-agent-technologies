
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

public class ElectionTriggerBehaviour extends CyclicBehaviour {
    private final CalculatorAgent agent;

    public ElectionTriggerBehaviour(CalculatorAgent a) {
        super(a);
        this.agent = a;
    }

    @Override
    public void action() {
        MessageTemplate mt = MessageTemplate.and(
                MessageTemplate.MatchPerformative(ACLMessage.INFORM),
                MessageTemplate.MatchProtocol(ElectionBehaviour.ELECTION_PROTOCOL));
        ACLMessage msg = myAgent.receive(mt);
        if (msg == null) { block(); return; }

        String content = msg.getContent();
        String[] parts = content.split(":");
        String senderName = parts[0];
        boolean isCandidate = parts.length < 2 || "1".equals(parts[1]);

        System.out.println(myAgent.getLocalName() +
                ": получил ELECTION от " + senderName +
                (isCandidate ? " (кандидат)" : " (не кандидат)"));

        if (isCandidate) {
            agent.pendingElections.add(senderName);
        }

        if (!agent.isElectionInProgress()) {
            System.out.println(myAgent.getLocalName() +
                    ": перевыборы объявлены — запускаю ElectionBehaviour");
            agent.startElectionIfIdle();
        }
    }
}