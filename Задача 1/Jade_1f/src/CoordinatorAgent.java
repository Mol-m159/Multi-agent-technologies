
import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.TickerBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.ContractNetResponder;

import java.util.ArrayList;
import java.util.List;

public class CoordinatorAgent extends Agent {

    public static final String PROTOCOL = "fipa-contract-net";
    public static final String ONTOLOGY = "sum";

    private static final long REFRESH_PERIOD = 5000;

    volatile List<AID> calculators = new ArrayList<>();

    @Override
    protected void setup() {
        System.out.println("Координатор " + getLocalName() + " запущен");

        addBehaviour(new TickerBehaviour(this, REFRESH_PERIOD) {
            @Override protected void onTick() { refreshCalculators(); }
        });
        refreshCalculators();

        addBehaviour(createCfpResponder());
    }

    private void refreshCalculators() {
        DFAgentDescription template = new DFAgentDescription();
        ServiceDescription sd = new ServiceDescription();
        sd.setType(CalculatorAgent.SERVICE_TYPE);
        template.addServices(sd);
        try {
            DFAgentDescription[] found = DFService.search(this, template);
            List<AID> list = new ArrayList<>(found.length);
            for (DFAgentDescription d : found) list.add(d.getName());
            if (!list.equals(calculators)) {
                calculators = list;
                System.out.println(getLocalName() +
                        ": список вычислителей обновлён (" + list.size() + ")");
            }
        } catch (FIPAException e) { e.printStackTrace(); }
    }

    private ContractNetResponder createCfpResponder() {
        MessageTemplate mt = MessageTemplate.and(
                MessageTemplate.MatchProtocol(PROTOCOL),
                MessageTemplate.MatchOntology(ONTOLOGY));

        return new ContractNetResponder(this, mt) {

            private boolean busy = false;

            @Override
            protected ACLMessage handleCfp(ACLMessage cfp) {
                if (busy) {
                    ACLMessage refuse = cfp.createReply();
                    refuse.setPerformative(ACLMessage.REFUSE);
                    refuse.setProtocol(PROTOCOL);
                    refuse.setOntology(ONTOLOGY);
                    System.out.println(getLocalName() +
                            ": занят -> REFUSE на CFP от " +
                            cfp.getSender().getLocalName() +
                            " (conv=" + cfp.getConversationId() + ")");
                    return refuse;
                }
                ACLMessage propose = cfp.createReply();
                propose.setPerformative(ACLMessage.PROPOSE);
                propose.setProtocol(PROTOCOL);
                propose.setOntology(ONTOLOGY);
                propose.setContent("READY");
                System.out.println(getLocalName() +
                        ": CFP '" + cfp.getContent() + "' от " +
                        cfp.getSender().getLocalName() +
                        " -> PROPOSE (conv=" + cfp.getConversationId() + ")");
                return propose;
            }

            @Override
            protected void handleRejectProposal(ACLMessage cfp,
                                                ACLMessage propose,
                                                ACLMessage reject) {
                System.out.println(getLocalName() +
                        ": REJECT_PROPOSAL от " + reject.getSender().getLocalName() +
                        " (conv=" + cfp.getConversationId() + ", не выбран)");
            }

            @Override
            protected ACLMessage handleAcceptProposal(ACLMessage cfp,
                                                      ACLMessage propose,
                                                      ACLMessage accept) {
                busy = true;
                String conv = accept.getConversationId();
                AID requester = accept.getSender();
                System.out.println(getLocalName() +
                        ": ACCEPT_PROPOSAL от " + requester.getLocalName() +
                        " (conv=" + conv + ") -> COMPUTING");

                refusePendingCfps();

                String result = computeSynchronously(accept.getContent(), conv);

                ACLMessage inform = accept.createReply();
                inform.setPerformative(ACLMessage.INFORM);
                inform.setProtocol(PROTOCOL);
                inform.setOntology(ONTOLOGY);
                inform.setContent(result);
                System.out.println(getLocalName() +
                        ": INFORM = " + result + " -> " +
                        requester.getLocalName() + " (conv=" + conv + ")");

                busy = false;
                return inform;
            }

            private String computeSynchronously(String content, String conv) {
                List<AID> targets = new ArrayList<>(calculators);
                if (targets.isEmpty()) return "ERROR:no-calculators";

                int a, b;
                try {
                    String[] parts = content.split(",");
                    a = Integer.parseInt(parts[0].trim());
                    b = Integer.parseInt(parts[1].trim());
                } catch (Exception e) {
                    return "ERROR:" + e.getMessage();
                }
                int total = b - a + 1;
                if (total <= 0) return "0";

                int n = targets.size();
                int base = total / n, rem = total % n;
                int start = a;
                int expected = 0;
                String innerConv = conv + "-inner";
                for (int i = 0; i < n; i++) {
                    int chunk = base + (i < rem ? 1 : 0);
                    if (chunk == 0) continue;
                    int end = start + chunk - 1;

                    ACLMessage req = new ACLMessage(ACLMessage.REQUEST);
                    req.addReceiver(targets.get(i));
                    req.setLanguage("sum");
                    req.setConversationId(innerConv);
                    req.setContent(start + "," + end);
                    send(req);
                    expected++;
                    start = end + 1;
                }
                System.out.println(getLocalName() +
                        ": раздал подзадачи (" + n + " вычислителей, conv=" + conv + ")");

                long acc = 0;
                long deadline = System.currentTimeMillis() + 30_000;   // 30 с максимум
                MessageTemplate confirmMt = MessageTemplate.and(
                        MessageTemplate.MatchPerformative(ACLMessage.CONFIRM),
                        MessageTemplate.MatchLanguage("sum"));
                MessageTemplate cfpMt = MessageTemplate.and(
                        MessageTemplate.MatchPerformative(ACLMessage.CFP),
                        MessageTemplate.MatchProtocol(PROTOCOL));

                while (expected > 0 && System.currentTimeMillis() < deadline) {
                    boolean progressed = false;

                    ACLMessage msg;
                    while ((msg = receive(confirmMt)) != null) {
                        if (!innerConv.equals(msg.getConversationId())) continue;
                        try { acc += Long.parseLong(msg.getContent().trim()); }
                        catch (NumberFormatException ignored) {}
                        expected--;
                        progressed = true;
                    }

                    ACLMessage extra;
                    while ((extra = receive(cfpMt)) != null) {
                        ACLMessage refuse = extra.createReply();
                        refuse.setPerformative(ACLMessage.REFUSE);
                        refuse.setProtocol(PROTOCOL);
                        refuse.setOntology(ONTOLOGY);
                        send(refuse);
                        System.out.println(getLocalName() +
                                ": занят -> REFUSE на CFP от " +
                                extra.getSender().getLocalName() +
                                " (conv=" + extra.getConversationId() + ")");
                    }

                    if (!progressed) {
                        try { Thread.sleep(50); } catch (InterruptedException ignored) {}
                    }
                }

                if (expected > 0) {
                    System.out.println(getLocalName() +
                            ": ТАЙМАУТ — не дождался " + expected + " CONFIRM'ов");
                    return "ERROR:timeout";
                }
                return String.valueOf(acc);
            }

            private void refusePendingCfps() {
                MessageTemplate cfpMt = MessageTemplate.and(
                        MessageTemplate.MatchPerformative(ACLMessage.CFP),
                        MessageTemplate.MatchProtocol(PROTOCOL));
                ACLMessage cfp;
                while ((cfp = receive(cfpMt)) != null) {
                    ACLMessage refuse = cfp.createReply();
                    refuse.setPerformative(ACLMessage.REFUSE);
                    refuse.setProtocol(PROTOCOL);
                    refuse.setOntology(ONTOLOGY);
                    send(refuse);
                    System.out.println(getLocalName() +
                            ": занят -> REFUSE на CFP от " +
                            cfp.getSender().getLocalName() +
                            " (conv=" + cfp.getConversationId() + ")");
                }
            }

            @Override
            public int onEnd() {
                addBehaviour(createCfpResponder());
                return super.onEnd();
            }
        };
    }
}