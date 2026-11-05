import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.TickerBehaviour;
import jade.core.behaviours.WakerBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.proto.ContractNetInitiator;

import java.util.Random;
import java.util.Vector;

public class CustomerAgent extends Agent {

    public static final String PROTOCOL = CoordinatorAgent.PROTOCOL;
    public static final String ONTOLOGY = CoordinatorAgent.ONTOLOGY;

    private final Random rnd = new Random();
    private int remaining;
    private int count, minA, maxB;
    private volatile AID currentCoordinator = null;

    @Override
    protected void setup() {
        Object[] args = getArguments();
        if (args == null || args.length < 3) {
            System.err.println("CustomerAgent: нужны аргументы (count,minA,maxB)");
            doDelete();
            return;
        }
        count = Integer.parseInt(args[0].toString());
        minA  = Integer.parseInt(args[1].toString());
        maxB  = Integer.parseInt(args[2].toString());
        remaining = count;

        System.out.println(getLocalName() + ": старт. CFP-сессий=" + count);

        addBehaviour(new WakerBehaviour(this, 90_000) {
            @Override protected void onWake() {
                System.out.println(getLocalName() +
                        ": таймаут (" + remaining + " сессий не завершено)");
                doDelete();
            }
        });

        addBehaviour(new TickerBehaviour(this, 1000) {
            int tries = 0;
            @Override protected void onTick() {
                tries++;
                if (currentCoordinator == null) {
                    currentCoordinator = findCoordinator();
                }
                if (currentCoordinator != null) {
                    System.out.println(getLocalName() +
                            ": нашёл координатора в DF -> " + currentCoordinator.getLocalName());
                    stop();
                    for (int i = 0; i < count; i++) {
                        int a = minA + rnd.nextInt(Math.max(1, maxB - minA));
                        int b = a + rnd.nextInt(Math.max(1, maxB - a));
                        startCnpSession(currentCoordinator, a, b, i);
                    }
                } else if (tries >= 30) {
                    System.out.println(getLocalName() +
                            ": координатор не найден за 30 с");
                    stop();
                    doDelete();
                }
            }
        });

        addBehaviour(new WakerBehaviour(this, 4000) {
            @Override protected void onWake() {
                if (currentCoordinator == null) {
                    currentCoordinator = findCoordinator();
                }
                if (currentCoordinator == null) {
                    System.out.println(getLocalName() +
                            ": координатор не найден");
                    doDelete();
                    return;
                }
                for (int i = 0; i < count; i++) {
                    int a = minA + rnd.nextInt(Math.max(1, maxB - minA));
                    int b = a + rnd.nextInt(Math.max(1, maxB - a));
                    startCnpSession(currentCoordinator, a, b, i);
                }
            }
        });
    }

    private AID findCoordinator() {
        DFAgentDescription template = new DFAgentDescription();
        ServiceDescription sd = new ServiceDescription();
        sd.setType(CoordinatorAgent.COORDINATOR_SERVICE_TYPE);
        template.addServices(sd);
        try {
            DFAgentDescription[] found = DFService.search(this, template);
            if (found.length > 0) return found[0].getName();
        } catch (FIPAException e) { e.printStackTrace(); }
        return null;
    }

    private void startCnpSession(AID coordinator, int a, int b, int index) {
        final ACLMessage cfp = new ACLMessage(ACLMessage.CFP);
        cfp.addReceiver(coordinator);
        cfp.setProtocol(PROTOCOL);
        cfp.setOntology(ONTOLOGY);
        cfp.setLanguage("sum");
        cfp.setConversationId(getLocalName() + "-cnp-" + index);
        cfp.setContent(a + "," + b);

        System.out.println(getLocalName() + ": CFP #" + index +
                " [" + a + ".." + b + "] -> " + coordinator.getLocalName() +
                " (conv=" + cfp.getConversationId() + ")");

        ContractNetInitiator initiator = new ContractNetInitiator(this, cfp) {

            @Override
            protected void handleAllResponses(Vector responses, Vector acceptances) {
                ACLMessage best = null;
                AID bestSender = null;
                for (Object o : responses) {
                    ACLMessage r = (ACLMessage) o;
                    if (r.getPerformative() == ACLMessage.PROPOSE && best == null) {
                        best = r; bestSender = r.getSender();
                    }
                }
                if (best == null) {
                    System.out.println(getLocalName() +
                            ": нет PROPOSE — сессия провалена (conv=" +
                            cfp.getConversationId() + ")");
                    decrementAndMaybeFinish();
                    return;
                }
                ACLMessage accept = best.createReply();
                accept.setPerformative(ACLMessage.ACCEPT_PROPOSAL);
                accept.setProtocol(PROTOCOL);
                accept.setOntology(ONTOLOGY);
                accept.setContent(cfp.getContent());
                acceptances.add(accept);
                System.out.println(getLocalName() +
                        ": ACCEPT_PROPOSAL -> " + bestSender.getLocalName() +
                        " (conv=" + cfp.getConversationId() + ")");
            }

            @Override
            protected void handleInform(ACLMessage inform) {
                System.out.println(getLocalName() +
                        ": INFORM = '" + inform.getContent() +
                        "' от " + inform.getSender().getLocalName() +
                        " (conv=" + inform.getConversationId() + ")");
                decrementAndMaybeFinish();
            }

            @Override
            protected void handleFailure(ACLMessage failure) {
                System.out.println(getLocalName() +
                        ": FAILURE от " + failure.getSender().getLocalName());
                decrementAndMaybeFinish();
            }
        };
        addBehaviour(initiator);
    }

    private synchronized void decrementAndMaybeFinish() {
        remaining--;
        if (remaining <= 0) {
            System.out.println(getLocalName() + ": все сессии завершены.");
            doDelete();
        }
    }
}