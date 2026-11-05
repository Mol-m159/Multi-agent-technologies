import jade.core.AID;
import jade.core.behaviours.Behaviour;
import jade.core.behaviours.WakerBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

import java.util.Set;
import java.util.TreeSet;

public class ElectionBehaviour extends Behaviour {

    public static final String ELECTION_PROTOCOL = "sum-election";
    public static final String CFP_PROTOCOL = "fipa-contract-net";

    private static final long ELECTION_TIMEOUT = 3000;

    private final CalculatorAgent agent;
    private final Set<String> candidates = new TreeSet<>();
    private boolean done = false;
    private boolean timeoutStarted = false;

    public ElectionBehaviour(CalculatorAgent a) {
        super(a);
        this.agent = a;
        candidates.add(a.getLocalName());
    }

    @Override
    public void action() {
        if (!timeoutStarted) {
            timeoutStarted = true;
            agent.addBehaviour(new WakerBehaviour(agent, 500) {
                @Override
                protected void onWake() {
                    broadcastElection();
                }
            });

            agent.addBehaviour(new WakerBehaviour(agent, ELECTION_TIMEOUT) {
                @Override
                protected void onWake() {
                    finalizeElection();
                }
            });
        }

        MessageTemplate mt = MessageTemplate.and(
                MessageTemplate.MatchPerformative(ACLMessage.INFORM),
                MessageTemplate.MatchProtocol(ELECTION_PROTOCOL));
        ACLMessage msg;
        while ((msg = agent.receive(mt)) != null) {
            String senderName = msg.getSender().getLocalName();
            if (candidates.add(senderName)) {
                System.out.println(agent.getLocalName() +
                        ": получил ELECTION от " + senderName);
            }
        }

        if (!done) block(100);
    }

    private void broadcastElection() {
        DFAgentDescription template = new DFAgentDescription();
        ServiceDescription sd = new ServiceDescription();
        sd.setType(CalculatorAgent.SERVICE_TYPE);
        template.addServices(sd);

        try {
            DFAgentDescription[] found = DFService.search(agent, template);
            System.out.println(agent.getLocalName() +
                    ": начинаю выборы, кандидатов в DF: " + found.length);

            for (DFAgentDescription d : found) {
                AID other = d.getName();
                if (other.equals(agent.getAID())) continue;

                ACLMessage el = new ACLMessage(ACLMessage.INFORM);
                el.addReceiver(other);
                el.setProtocol(ELECTION_PROTOCOL);
                el.setContent(agent.getLocalName());
                agent.send(el);
            }
        } catch (FIPAException e) {
            e.printStackTrace();
        }
    }

    private void finalizeElection() {
        if (done) return;

        String winner = null;
        for (String c : candidates) {
            if (winner == null || c.compareTo(winner) > 0) winner = c;
        }

        System.out.println(agent.getLocalName() +
                ": выборы завершены. Кандидаты = " + candidates +
                ", победитель = " + winner);

        if (agent.getLocalName().equals(winner)) {
            System.out.println(agent.getLocalName() +
                    ": Я КООРДИНАТОР — регистрируюсь в DF как " +
                    CoordinatorAgent.COORDINATOR_SERVICE_TYPE);
            agent.becomeCoordinator();
        } else {
            System.out.println(agent.getLocalName() +
                    ": остаюсь вычислителем (координатор = " + winner + ")");
        }

        done = true;
    }

    @Override
    public boolean done() { return done; }
}