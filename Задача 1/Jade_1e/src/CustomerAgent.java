import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.WakerBehaviour;
import jade.lang.acl.ACLMessage;
import jade.proto.ContractNetInitiator;

import java.util.Arrays;
import java.util.Random;
import java.util.Vector;

public class CustomerAgent extends Agent {

    public static final String PROTOCOL = CoordinatorAgent.PROTOCOL;
    public static final String ONTOLOGY = CoordinatorAgent.ONTOLOGY;

    private final Random rnd = new Random();
    private int remaining;

    @Override
    protected void setup() {
        Object[] args = getArguments();
        if (args == null || args.length < 4) {
            System.err.println("CustomerAgent: нужны аргументы (coordsCsv,count,minA,maxB)");
            doDelete();
            return;
        }
        String[] coordNames = args[0].toString().split(",");
        int count = Integer.parseInt(args[1].toString());
        int minA  = Integer.parseInt(args[2].toString());
        int maxB  = Integer.parseInt(args[3].toString());

        remaining = count;
        System.out.println(getLocalName() + ": старт. Координаторы=" +
                Arrays.toString(coordNames) + ", CFP-сессий=" + count);

        addBehaviour(new WakerBehaviour(this, 60_000) {
            @Override protected void onWake() {
                System.out.println(getLocalName() +
                        ": таймаут (" + remaining + " сессий не завершено)");
                doDelete();
            }
        });

        for (int i = 0; i < count; i++) {
            int a = minA + rnd.nextInt(Math.max(1, maxB - minA));
            int b = a + rnd.nextInt(Math.max(1, maxB - a));
            startCnpSession(coordNames, a, b, i);
        }
    }

    private void startCnpSession(String[] coordNames, int a, int b, int index) {
        final ACLMessage cfp = new ACLMessage(ACLMessage.CFP);
        for (String c : coordNames) {
            cfp.addReceiver(new AID(c, AID.ISLOCALNAME));
        }
        cfp.setProtocol(PROTOCOL);
        cfp.setOntology(ONTOLOGY);
        cfp.setLanguage("sum");
        cfp.setConversationId(getLocalName() + "-cnp-" + index);
        cfp.setContent(a + "," + b);

        System.out.println(getLocalName() + ": CFP #" + index +
                " [" + a + ".." + b + "] -> " + Arrays.toString(coordNames) +
                " (conv=" + cfp.getConversationId() + ")");

        ContractNetInitiator initiator = new ContractNetInitiator(this, cfp) {

            @Override
            protected void handleAllResponses(Vector responses, Vector acceptances) {
                ACLMessage bestPropose = null;
                AID bestSender = null;
                for (Object o : responses) {
                    ACLMessage r = (ACLMessage) o;
                    if (r.getPerformative() == ACLMessage.PROPOSE && bestPropose == null) {
                        bestPropose = r;
                        bestSender = r.getSender();
                    } else if (r.getPerformative() == ACLMessage.REFUSE) {
                        System.out.println(getLocalName() +
                                ": REFUSE от " + r.getSender().getLocalName() +
                                " (conv=" + r.getConversationId() + ")");
                    }
                }

                if (bestPropose == null) {
                    System.out.println(getLocalName() +
                            ": нет PROPOSE — сессия провалена (conv=" +
                            cfp.getConversationId() + ")");
                    decrementAndMaybeFinish();
                    return;
                }

                ACLMessage accept = bestPropose.createReply();
                accept.setPerformative(ACLMessage.ACCEPT_PROPOSAL);
                accept.setProtocol(PROTOCOL);
                accept.setOntology(ONTOLOGY);
                accept.setContent(cfp.getContent());
                acceptances.add(accept);
                System.out.println(getLocalName() +
                        ": ACCEPT_PROPOSAL -> " + bestSender.getLocalName() +
                        " (conv=" + cfp.getConversationId() + ")");

                for (Object o : responses) {
                    ACLMessage r = (ACLMessage) o;
                    if (r.getPerformative() == ACLMessage.PROPOSE &&
                            !r.getSender().equals(bestSender)) {
                        ACLMessage reject = r.createReply();
                        reject.setPerformative(ACLMessage.REJECT_PROPOSAL);
                        reject.setProtocol(PROTOCOL);
                        reject.setOntology(ONTOLOGY);
                        acceptances.add(reject);
                    }
                }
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