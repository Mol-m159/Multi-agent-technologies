
import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.Behaviour;
import jade.core.behaviours.FSMBehaviour;
import jade.core.behaviours.TickerBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

import java.util.ArrayList;
import java.util.List;

public class CoordinatorAgent extends Agent {

    public static final String ST_WAIT = "WAITING";
    public static final String ST_COMP = "COMPUTING";

    private static final long REFRESH_PERIOD = 5000;

    volatile List<AID> calculators = new ArrayList<>();

    public static class SharedState {
        ACLMessage incoming;
        String convId;
        int expected;
        long acc;
        AID requester;
    }

    @Override
    protected void setup() {
        System.out.println("Координатор " + getLocalName() + " запущен");

        addBehaviour(new TickerBehaviour(this, REFRESH_PERIOD) {
            @Override protected void onTick() { refreshCalculators(); }
        });
        refreshCalculators();

        SharedState shared = new SharedState();
        FSMBehaviour fsm = new FSMBehaviour(this);

        fsm.registerFirstState(new CoordWaiting(this, shared), ST_WAIT);
        fsm.registerState     (new CoordComputing(this, shared), ST_COMP);
        fsm.registerTransition(ST_WAIT, ST_COMP, 0);
        fsm.registerTransition(ST_COMP, ST_WAIT, 0);

        addBehaviour(fsm);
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
                        ": список вычислителей обновлён -> " + list);
            }
        } catch (FIPAException e) { e.printStackTrace(); }
    }


    private static class CoordWaiting extends Behaviour {
        private final CoordinatorAgent agent;
        private final SharedState shared;
        private boolean finished = false;

        CoordWaiting(CoordinatorAgent a, SharedState s) { agent = a; shared = s; }

        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.and(
                    MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                    MessageTemplate.MatchLanguage("sum"));
            ACLMessage msg = agent.receive(mt);
            if (msg == null) { block(); return; }

            shared.incoming = msg;
            shared.requester = msg.getSender();
            shared.convId = msg.getConversationId() != null
                    ? msg.getConversationId()
                    : "sum-" + System.currentTimeMillis() + "-" + System.nanoTime();
            shared.acc = 0;
            shared.expected = 0;

            System.out.println(agent.getLocalName() +
                    ": получен клиентский REQUEST '" + msg.getContent() +
                    "' от " + msg.getSender().getLocalName() + " -> COMPUTING");
            finished = true;
        }

        @Override public boolean done() { return finished; }
        @Override public void reset() { finished = false; super.reset(); }
    }

    private static class CoordComputing extends Behaviour {
        private final CoordinatorAgent agent;
        private final SharedState shared;
        private boolean finished = false;
        private boolean dispatched = false;

        CoordComputing(CoordinatorAgent a, SharedState s) { agent = a; shared = s; }

        @Override
        public void action() {
            MessageTemplate clientMt = MessageTemplate.and(
                    MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                    MessageTemplate.MatchLanguage("sum"));
            ACLMessage extra;
            while ((extra = agent.receive(clientMt)) != null) {
                ACLMessage refuse = extra.createReply();
                refuse.setPerformative(ACLMessage.REFUSE);
                refuse.setLanguage("sum");
                refuse.setContent("Координатор занят");
                agent.send(refuse);
                System.out.println(agent.getLocalName() +
                        ": занят -> REFUSE для " + extra.getSender().getLocalName());
            }

            if (!dispatched) {
                List<AID> targets = new ArrayList<>(agent.calculators);
                if (targets.isEmpty()) {
                    ACLMessage fail = shared.incoming.createReply();
                    fail.setPerformative(ACLMessage.FAILURE);
                    fail.setContent("Нет вычислителей в DF");
                    agent.send(fail);
                    finished = true;
                    return;
                }
                try {
                    String[] parts = shared.incoming.getContent().split(",");
                    int a = Integer.parseInt(parts[0].trim());
                    int b = Integer.parseInt(parts[1].trim());
                    int total = b - a + 1;
                    int n = targets.size();
                    if (total <= 0) {
                        ACLMessage reply = shared.incoming.createReply();
                        reply.setPerformative(ACLMessage.CONFIRM);
                        reply.setLanguage("sum");
                        reply.setContent("0");
                        agent.send(reply);
                        finished = true;
                        return;
                    }
                    int base = total / n, rem = total % n;
                    int start = a;
                    shared.expected = 0;
                    for (int i = 0; i < n; i++) {
                        int chunk = base + (i < rem ? 1 : 0);
                        if (chunk == 0) continue;
                        int end = start + chunk - 1;

                        ACLMessage req = new ACLMessage(ACLMessage.REQUEST);
                        req.addReceiver(targets.get(i));
                        req.setLanguage("sum");
                        req.setConversationId(shared.convId);
                        req.setContent(start + "," + end);
                        agent.send(req);
                        shared.expected++;
                        start = end + 1;
                    }
                    System.out.println(agent.getLocalName() +
                            ": распределил на " + n + " вычислителей (conv=" +
                            shared.convId + ")");
                    dispatched = true;
                } catch (Exception e) {
                    ACLMessage fail = shared.incoming.createReply();
                    fail.setPerformative(ACLMessage.FAILURE);
                    fail.setContent("Ошибка: " + e.getMessage());
                    agent.send(fail);
                    finished = true;
                }
                return;
            }

            MessageTemplate confirmMt = MessageTemplate.and(
                    MessageTemplate.MatchPerformative(ACLMessage.CONFIRM),
                    MessageTemplate.MatchLanguage("sum"));
            ACLMessage msg;
            boolean any = false;
            while ((msg = agent.receive(confirmMt)) != null) {
                if (!shared.convId.equals(msg.getConversationId())) continue;
                try { shared.acc += Long.parseLong(msg.getContent().trim()); }
                catch (NumberFormatException ignored) {}
                shared.expected--;
                any = true;
            }

            if (shared.expected <= 0 && any) {
                ACLMessage reply = new ACLMessage(ACLMessage.CONFIRM);
                reply.addReceiver(shared.requester);
                reply.setLanguage("sum");
                reply.setConversationId(shared.convId);
                reply.setContent(String.valueOf(shared.acc));
                agent.send(reply);
                System.out.println(agent.getLocalName() +
                        ": итог = " + shared.acc + " -> WAITING");
                finished = true;
            } else if (!any) {
                block(50);
            }
        }

        @Override public boolean done() { return finished; }
        @Override public void reset() {
            finished = false;
            dispatched = false;
            super.reset();
        }
    }
}