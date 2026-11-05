import jade.core.Agent;
import jade.core.behaviours.Behaviour;
import jade.core.behaviours.FSMBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

public class CalculatorAgent extends Agent {

    public static final String SERVICE_TYPE = "sum-calculator";
    public static final String SERVICE_NAME = "sum";

    public static final String ST_WAIT = "WAITING";
    public static final String ST_COMP = "COMPUTING";

    public static class SharedState {
        ACLMessage pending;
        long result;
    }

    @Override
    protected void setup() {
        System.out.println("Вычислитель " + getLocalName() + " запущен");

        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());
        ServiceDescription sd = new ServiceDescription();
        sd.setType(SERVICE_TYPE);
        sd.setName(SERVICE_NAME);
        dfd.addServices(sd);
        try { DFService.register(this, dfd); }
        catch (FIPAException e) { e.printStackTrace(); doDelete(); return; }

        SharedState shared = new SharedState();
        FSMBehaviour fsm = new FSMBehaviour(this);

        fsm.registerFirstState(new WaitingState(this, shared), ST_WAIT);
        fsm.registerState     (new ComputingState(this, shared), ST_COMP);

        fsm.registerTransition(ST_WAIT, ST_COMP, 0);
        fsm.registerTransition(ST_COMP, ST_WAIT, 0);

        addBehaviour(fsm);
    }

    @Override
    protected void takeDown() {
        try { DFService.deregister(this); }
        catch (FIPAException e) { e.printStackTrace(); }
    }


    private static class WaitingState extends Behaviour {
        private final CalculatorAgent agent;
        private final SharedState shared;
        private boolean finished = false;

        WaitingState(CalculatorAgent a, SharedState s) { this.agent = a; this.shared = s; }

        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.and(
                    MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                    MessageTemplate.MatchLanguage("sum"));
            ACLMessage msg = agent.receive(mt);
            if (msg == null) { block(); return; }

            shared.pending = msg;
            System.out.println(agent.getLocalName() +
                    ": получен REQUEST '" + msg.getContent() + "' -> COMPUTING");
            finished = true;
        }

        @Override public boolean done() { return finished; }
        @Override public void reset() { finished = false; super.reset(); }
    }

    private static class ComputingState extends Behaviour {
        private final CalculatorAgent agent;
        private final SharedState shared;
        private boolean finished = false;

        ComputingState(CalculatorAgent a, SharedState s) { this.agent = a; this.shared = s; }

        @Override
        public void action() {
            if (shared.pending == null) { finished = true; return; }

            MessageTemplate mt = MessageTemplate.and(
                    MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                    MessageTemplate.MatchLanguage("sum"));
            ACLMessage extra;
            while ((extra = agent.receive(mt)) != null) {
                ACLMessage refuse = extra.createReply();
                refuse.setPerformative(ACLMessage.REFUSE);
                refuse.setLanguage("sum");
                refuse.setContent("Вычислитель занят");
                agent.send(refuse);
                System.out.println(agent.getLocalName() +
                        ": занят -> REFUSE для " + extra.getSender().getLocalName());
            }

            try {
                String[] parts = shared.pending.getContent().split(",");
                int a = Integer.parseInt(parts[0].trim());
                int b = Integer.parseInt(parts[1].trim());
                long sum = 0;
                for (int i = a; i <= b; i++) sum += i;
                shared.result = sum;

                ACLMessage reply = shared.pending.createReply();
                reply.setPerformative(ACLMessage.CONFIRM);
                reply.setLanguage("sum");
                reply.setContent(String.valueOf(sum));
                agent.send(reply);

                System.out.println(agent.getLocalName() +
                        ": посчитал [" + a + ".." + b + "] = " + sum + " -> WAITING");
            } catch (Exception e) {
                ACLMessage reply = shared.pending.createReply();
                reply.setPerformative(ACLMessage.FAILURE);
                reply.setContent("Ошибка: " + e.getMessage());
                agent.send(reply);
            }

            shared.pending = null;
            finished = true;
        }

        @Override public boolean done() { return finished; }
        @Override public void reset() { finished = false; super.reset(); }
    }
}