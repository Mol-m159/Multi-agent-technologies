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
    private static final long ELECTION_TIMEOUT = 3000;
    private final CalculatorAgent agent;
    private final Set<String> candidates = new TreeSet<>();
    private boolean done = false;
    private boolean started = false;

    public ElectionBehaviour(CalculatorAgent a) {
        super(a);
        this.agent = a;
        if (!a.isCoordinator() && !a.isExcludedFromNextElection()) {
            candidates.add(a.getLocalName());
        }
        candidates.addAll(a.pendingElections);
        a.pendingElections.clear();
    }

    @Override
    public void action() {
        if (!started) {
            started = true;

            agent.addBehaviour(new WakerBehaviour(agent, 500) {
                @Override protected void onWake() { broadcastElection(); }
            });

            agent.addBehaviour(new WakerBehaviour(agent, ELECTION_TIMEOUT) {
                @Override protected void onWake() { finalizeElection(); }
            });
        }

        MessageTemplate mt = MessageTemplate.and(
                MessageTemplate.MatchPerformative(ACLMessage.INFORM),
                MessageTemplate.MatchProtocol(ELECTION_PROTOCOL));
        ACLMessage msg;
        if (!agent.pendingElections.isEmpty()) {
            synchronized (agent.pendingElections) {
                for (String s : agent.pendingElections) {
                    if (candidates.add(s)) {
                        System.out.println(agent.getLocalName() +
                                ": получил ELECTION от " + s + " (через pending)");
                    }
                }
                agent.pendingElections.clear();
            }
        }

        if (!done) block(100);
    }

    private void broadcastElection() {
        boolean iAmCandidate = !agent.isExcludedFromNextElection() && !agent.isCoordinator();
        String myFlag = iAmCandidate ? "1" : "0";

        DFAgentDescription template = new DFAgentDescription();
        ServiceDescription sd = new ServiceDescription();
        sd.setType(CalculatorAgent.SERVICE_TYPE);
        template.addServices(sd);
        try {
            DFAgentDescription[] found = DFService.search(agent, template);
            System.out.println(agent.getLocalName() +
                    ": начинаю выборы, кандидатов в DF: " + found.length +
                    ", " + (iAmCandidate ? "участвую" : "НЕ участвую"));
            for (DFAgentDescription d : found) {
                AID other = d.getName();
                if (other.equals(agent.getAID())) continue;
                ACLMessage el = new ACLMessage(ACLMessage.INFORM);
                el.addReceiver(other);
                el.setProtocol(ELECTION_PROTOCOL);
                el.setContent(agent.getLocalName() + ":" + myFlag);
                agent.send(el);
            }
        } catch (FIPAException e) { e.printStackTrace(); }
    }

    private void finalizeElection() {
        if (done) return;
        if (candidates.isEmpty()) {
            System.out.println(agent.getLocalName() +
                    ": нет кандидатов — остаюсь координатором (безальтернативно)");
            if (!agent.isCoordinator()) agent.becomeCoordinator();
            agent.setExcludeFromNextElection(false);
            done = true;
            agent.currentElectionFinished(this);
            return;
        }

        String winner = null;
        for (String c : candidates) {
            if (winner == null || c.compareTo(winner) > 0) winner = c;
        }

        System.out.println(agent.getLocalName() +
                ": выборы завершены. Кандидаты = " + candidates +
                ", победитель = " + winner);

        if (agent.getLocalName().equals(winner)) {
            if (!agent.isCoordinator()) {
                System.out.println(agent.getLocalName() +
                        ": Я КООРДИНАТОР —  " +
                        CoordinatorAgent.COORDINATOR_SERVICE_TYPE);
                agent.becomeCoordinator();
            } else {
                System.out.println(agent.getLocalName() +
                        ": переизбран координатором");
            }
        } else {
            System.out.println(agent.getLocalName() +
                    ": остаюсь вычислителем (координатор = " + winner + ")");
        }

        agent.setExcludeFromNextElection(false);
        done = true;
        agent.currentElectionFinished(this);
    }

    @Override
    public boolean done() { return done; }
}